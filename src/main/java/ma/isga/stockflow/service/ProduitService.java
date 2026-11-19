package ma.isga.stockflow.service;

import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Consultation, creation, modification et archivage des produits
 * (SAD-9, US-06, US-07, US-08).
 *
 * La consultation est en lecture seule ; la creation, la modification et
 * l'archivage portent @Transactional. Le tri est restreint a une liste blanche
 * de colonnes pour eviter tout tri arbitraire (et toute erreur de propriete
 * non triable). L'archivage est une suppression logique : aucune ligne n'est
 * jamais supprimee, seul le champ archive bascule.
 */
@Service
@Transactional(readOnly = true)
public class ProduitService {

    /** Colonnes reellement triables cote serveur. */
    public static final Set<String> CHAMPS_TRIABLES =
            Set.of("reference", "nom", "prix", "stockActuel", "seuil", "fournisseur.nom");

    public static final String MESSAGE_ARCHIVE = "Produit archive : reactivez-le avant de le modifier.";

    public static final String TRI_DEFAUT = "nom";
    public static final int TAILLE_DEFAUT = 20;
    public static final int TAILLE_MAX = 100;

    private final ProduitRepository repository;
    private final FournisseurRepository fournisseurs;

    public ProduitService(ProduitRepository repository, FournisseurRepository fournisseurs) {
        this.repository = repository;
        this.fournisseurs = fournisseurs;
    }

    /** Recherche des produits actifs (raccourci utilise par les autres modules). */
    public Page<Produit> rechercher(String q, int page, int size, String tri, String dir) {
        return rechercher(q, page, size, tri, dir, false);
    }

    /**
     * Recherche paginee et triee des produits, sur un seul etat (actifs ou archives).
     *
     * @param q        terme de recherche (nom, reference ou fournisseur) ; peut etre nul
     * @param page     numero de page (0 = premiere)
     * @param size     nombre d'elements par page
     * @param tri      colonne de tri (whitelist {@link #CHAMPS_TRIABLES})
     * @param dir      sens du tri ("asc" ou "desc")
     * @param archives false = produits actifs, true = produits archives
     */
    public Page<Produit> rechercher(String q, int page, int size, String tri, String dir,
                                    boolean archives) {
        String terme = q == null ? "" : q.trim();
        int taille = (size < 1 || size > TAILLE_MAX) ? TAILLE_DEFAUT : size;
        int numeroPage = Math.max(page, 0);

        String colonne = CHAMPS_TRIABLES.contains(tri) ? tri : TRI_DEFAUT;
        Sort.Direction sens = "desc".equalsIgnoreCase(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(sens, colonne);

        Page<Produit> resultat = repository.rechercher(
                terme, archives, PageRequest.of(numeroPage, taille, sort));

        // Si la page demandee depasse la derniere page (ex. apres un changement
        // de filtre), on retombe sur la derniere page disponible.
        if (resultat.getTotalPages() > 0 && numeroPage >= resultat.getTotalPages()) {
            Pageable derniere = PageRequest.of(resultat.getTotalPages() - 1, taille, sort);
            resultat = repository.rechercher(terme, archives, derniere);
        }
        return resultat;
    }

    /** Fournisseurs actifs proposes dans les formulaires (US-06, US-07). */
    @Transactional(readOnly = true)
    public List<Fournisseur> fournisseursActifs() {
        return fournisseurs.findByArchiveFalseOrderByNomAsc();
    }

    /** Charge un produit (avec son fournisseur) ou leve une erreur metier lisible. */
    @Transactional(readOnly = true)
    public Produit parId(Long id) {
        return repository.findWithFournisseurById(id)
                .orElseThrow(() -> new MetierException("Produit introuvable."));
    }

    /**
     * Cree un produit (US-06).
     *
     * La reference est unique sans tenir compte de la casse : le controle
     * applicatif donne un message lisible et la contrainte d'unicite de la
     * table protege contre une collision concurrente.
     */
    @Transactional
    public Produit creer(ProduitForm form) {
        String reference = form.getReference().trim();

        if (repository.existsByReferenceIgnoreCase(reference)) {
            throw new MetierException("La reference " + reference + " existe deja.");
        }

        Fournisseur fournisseur = fournisseurs.findById(form.getFournisseurId())
                .filter(f -> !f.isArchive())
                .orElseThrow(() -> new MetierException("Fournisseur introuvable ou archive."));

        Produit produit = new Produit(
                reference,
                form.getNom().trim(),
                form.getPrix(),
                form.getStockActuel(),
                form.getSeuil(),
                fournisseur);
        produit.setDescription(form.getDescription());

        try {
            return repository.saveAndFlush(produit);
        } catch (DataIntegrityViolationException e) {
            throw new MetierException("La reference " + reference + " existe deja.");
        }
    }

    /**
     * Modifie un produit (US-07).
     *
     * Seuls nom, description, prix, seuil et fournisseur sont mis a jour.
     * La reference et le stockActuel sont deliberement ignores : le readonly
     * HTML n'est qu'un confort et un client peut falsifier la requete, les
     * valeurs de la base font donc foi. Le stock n'evolue que par mouvement
     * de stock.
     *
     * Le fournisseur n'est revalide (existant, non archive) que s'il change :
     * un produit dont le fournisseur a ete archive entre-temps reste modifiable
     * tant qu'on ne lui en substitue pas un autre.
     */
    @Transactional
    public Produit modifier(Long id, ProduitForm form) {
        Produit produit = parId(id);
        if (produit.isArchive()) {
            throw new MetierException(MESSAGE_ARCHIVE);
        }

        Fournisseur fournisseur = produit.getFournisseur();
        Long fournisseurActuel = fournisseur == null ? null : fournisseur.getId();
        if (!Objects.equals(fournisseurActuel, form.getFournisseurId())) {
            if (form.getFournisseurId() == null) {
                throw new MetierException("Le fournisseur est obligatoire.");
            }
            fournisseur = fournisseurs.findById(form.getFournisseurId())
                    .filter(f -> !f.isArchive())
                    .orElseThrow(() -> new MetierException("Fournisseur introuvable ou archive."));
        }

        String description = form.getDescription();
        produit.setNom(form.getNom().trim());
        produit.setDescription(description == null || description.isBlank() ? null : description.trim());
        produit.setPrix(form.getPrix());
        produit.setSeuil(form.getSeuil());
        produit.setFournisseur(fournisseur);
        // Ni reference ni stockActuel : voir le Javadoc de la methode.

        return repository.saveAndFlush(produit);
    }

    // ---------- Archivage / reactivation (US-08) ----------

    /**
     * Archive un produit : suppression logique, jamais de DELETE. La ligne et
     * ses cles etrangeres (mouvements, commandes) restent intactes, seule la
     * visibilite change. L'operation est idempotente : archiver un produit deja
     * archive ne levera pas d'erreur.
     */
    @Transactional
    public Produit archiver(Long id) {
        Produit produit = parId(id);
        if (!produit.isArchive()) {
            produit.setArchive(true);
            repository.save(produit);
        }
        return produit;
    }

    /** Reactivation d'un produit archive : il reapparait dans les listes par defaut. */
    @Transactional
    public Produit reactiver(Long id) {
        Produit produit = parId(id);
        if (produit.isArchive()) {
            produit.setArchive(false);
            repository.save(produit);
        }
        return produit;
    }
}
