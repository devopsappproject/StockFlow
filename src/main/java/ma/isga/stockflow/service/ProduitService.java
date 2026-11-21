package ma.isga.stockflow.service;

import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Consultation, creation, modification, archivage et export CSV des produits
 * (SAD-9, SAD-38, US-06, US-07, US-08).
 *
 * La consultation est en lecture seule ; la creation, la modification et
 * l'archivage portent @Transactional. Le tri est restreint a une liste blanche
 * de colonnes pour eviter tout tri arbitraire (et toute erreur de propriete
 * non triable). L'archivage est une suppression logique : aucune ligne n'est
 * jamais supprimee, seul le champ archive bascule.
 *
 * L'export (SAD-38) reutilise exactement les memes filtres que la liste et le
 * service generique d'export CSV (BOM, separateur ';', CRLF, echappement et
 * protection contre les injections de formules).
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

    /** Colonnes du CSV produits, dans l'ordre impose par le ticket SAD-38. */
    public static final List<ColonneCsv<Produit>> COLONNES_EXPORT = List.of(
            ColonneCsv.de("Reference", p -> FormatCsv.texte(p.getReference())),
            ColonneCsv.de("Nom", p -> FormatCsv.texte(p.getNom())),
            ColonneCsv.de("Fournisseur",
                    p -> p.getFournisseur() == null ? "" : FormatCsv.texte(p.getFournisseur().getNom())),
            ColonneCsv.de("Prix", p -> FormatCsv.montant(p.getPrix())),
            ColonneCsv.de("Stock actuel", p -> FormatCsv.entier(p.getStockActuel())),
            ColonneCsv.de("Seuil", p -> FormatCsv.entier(p.getSeuil())),
            ColonneCsv.de("Sous le seuil", p -> FormatCsv.ouiNon(p.estSousSeuil())),
            ColonneCsv.de("Statut", p -> p.isArchive() ? "Archive" : "Actif"));

    private final ProduitRepository repository;
    private final FournisseurRepository fournisseurs;
    private final ExportCsvService exportCsv;
    private final MouvementStockRepository mouvements;
    private final AlerteStockService alertes;

    public ProduitService(ProduitRepository repository, FournisseurRepository fournisseurs,
                          ExportCsvService exportCsv, MouvementStockRepository mouvements,
                          AlerteStockService alertes) {
        this.repository = repository;
        this.fournisseurs = fournisseurs;
        this.exportCsv = exportCsv;
        this.mouvements = mouvements;
        this.alertes = alertes;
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
        String terme = termeDeRecherche(q);
        int taille = (size < 1 || size > TAILLE_MAX) ? TAILLE_DEFAUT : size;
        int numeroPage = Math.max(page, 0);

        Sort sort = triValide(tri, dir);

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

    // ---------- Export CSV (SAD-38) ----------

    /**
     * Liste des produits a exporter, avec exactement les memes filtres que la
     * liste ({@link #rechercher(String, int, int, String, String, boolean)}),
     * mais sans pagination.
     *
     * @param recherche terme de recherche (nom, reference ou fournisseur)
     * @param archives  false = produits actifs, true = produits archives
     * @param tri       colonne de tri (whitelist {@link #CHAMPS_TRIABLES})
     * @param croissant true = ascendant, false = descendant
     */
    public List<Produit> listerPourExport(String recherche, boolean archives,
                                          String tri, boolean croissant) {
        return listerPourExport(recherche, archives, tri, croissant ? "asc" : "desc");
    }

    /** Variante acceptant le sens de tri sous la forme utilisee par la liste. */
    public List<Produit> listerPourExport(String recherche, boolean archives,
                                          String tri, String dir) {
        return repository.rechercherTous(
                archives, termeDeRecherche(recherche), triValide(tri, dir));
    }

    /**
     * Genere le CSV complet d'une liste de produits (BOM UTF-8, en-tetes,
     * separateur ';', CRLF, echappement et protection anti-formules).
     *
     * <p>La liste est deja chargee en memoire par {@link #listerPourExport} ;
     * le volume d'un catalogue de produits reste raisonnable. L'ecriture
     * proprement dite se fait neanmoins au fil de l'eau dans le flux fourni
     * via {@link #ecrireCsv(Collection, OutputStream)}.</p>
     */
    public String genererCsv(List<Produit> produits) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        ecrireCsv(produits, sortie);
        return sortie.toString(StandardCharsets.UTF_8);
    }

    /** Ecrit le CSV dans un flux deja ouvert (celui de la reponse HTTP). */
    public void ecrireCsv(Collection<Produit> produits, OutputStream sortie) {
        exportCsv.ecrire(produits, COLONNES_EXPORT, sortie);
    }

    /** Normalisation du terme saisi : identique pour la liste et l'export. */
    private String termeDeRecherche(String q) {
        return q == null ? "" : q.trim();
    }

    /** Tri de la liste et de l'export : meme whitelist et meme valeur par defaut. */
    private Sort triValide(String tri, String dir) {
        String colonne = CHAMPS_TRIABLES.contains(tri) ? tri : TRI_DEFAUT;
        Sort.Direction sens = "desc".equalsIgnoreCase(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        return Sort.by(sens, colonne);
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
     * Dix derniers mouvements de stock d'un produit, pour sa fiche detaillee
     * (US-10). Le tri descendant et la limite sont appliques en base par
     * {@link MouvementStockRepository#findTop10ByProduitIdOrderByDateDesc}.
     *
     * <p>Le module des mouvements (SAD-14 / SAD-15) est disponible. Si les
     * mouvements n'existent pas encore dans une autre version du projet, ce
     * point est celui ou brancher une liste vide ({@code List.of()}).</p>
     */
    @Transactional(readOnly = true)
    public List<MouvementStock> derniersMouvements(Long produitId) {
        return mouvements.findTop10ByProduitIdOrderByDateDesc(produitId);
    }

    @Transactional(readOnly = true)
    public List<AlerteStock> alertesNonResolues(Long produitId) {
        return alertes.alertesNonResolues(produitId);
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
        produit.setPrixAchat(form.getPrixAchat());

        Produit enregistre;
        try {
            enregistre = repository.saveAndFlush(produit);
        } catch (DataIntegrityViolationException e) {
            throw new MetierException("La reference " + reference + " existe deja.");
        }

        // Un produit peut naitre deja sous son seuil : l'alerte doit exister
        // des la creation, sans attendre un premier mouvement de stock (SAD-48).
        alertes.verifier(enregistre);
        return enregistre;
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
        produit.setPrixAchat(form.getPrixAchat());
        produit.setSeuil(form.getSeuil());
        produit.setFournisseur(fournisseur);
        // Ni reference ni stockActuel : voir le Javadoc de la methode.

        Produit enregistre = repository.saveAndFlush(produit);

        // Le stock n'a pas bouge, mais le seuil a pu changer : monter le seuil
        // fait passer le produit en alerte, le descendre l'en fait sortir.
        alertes.verifier(enregistre);
        return enregistre;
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
            // Un produit sorti du catalogue n'est plus a reapprovisionner :
            // son alerte ne doit plus peser sur le compteur (SAD-48).
            alertes.verifier(produit);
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
            // Le produit revient au catalogue : si son stock est toujours sous
            // le seuil, l'alerte doit etre relevee (SAD-48).
            alertes.verifier(produit);
        }
        return produit;
    }
}
