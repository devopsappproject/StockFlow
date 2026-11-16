package ma.isga.stockflow.service;

import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.ProduitRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Consultation des produits : recherche, pagination et tri.
 *
 * Toutes les operations sont en lecture seule. Le tri est restreint a une
 * liste blanche de colonnes pour eviter tout tri arbitraire (et toute erreur
 * de propriete non triable).
 */
@Service
@Transactional(readOnly = true)
public class ProduitService {

    /** Colonnes reellement triables cote serveur. */
    public static final Set<String> CHAMPS_TRIABLES =
            Set.of("reference", "nom", "prix", "stockActuel", "seuil", "fournisseur.nom");

    public static final String TRI_DEFAUT = "nom";
    public static final int TAILLE_DEFAUT = 20;
    public static final int TAILLE_MAX = 100;

    private final ProduitRepository repository;

    public ProduitService(ProduitRepository repository) {
        this.repository = repository;
    }

    /**
     * Recherche paginee et triee des produits.
     *
     * @param q    terme de recherche (nom, reference ou fournisseur) ; peut etre nul
     * @param page numero de page (0 = premiere)
     * @param size nombre d'elements par page
     * @param tri  colonne de tri (whitelist {@link #CHAMPS_TRIABLES})
     * @param dir  sens du tri ("asc" ou "desc")
     */
    public Page<Produit> rechercher(String q, int page, int size, String tri, String dir) {
        String terme = q == null ? "" : q.trim();
        int taille = (size < 1 || size > TAILLE_MAX) ? TAILLE_DEFAUT : size;
        int numeroPage = Math.max(page, 0);

        String colonne = CHAMPS_TRIABLES.contains(tri) ? tri : TRI_DEFAUT;
        Sort.Direction sens = "desc".equalsIgnoreCase(dir) ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(sens, colonne);

        Page<Produit> resultat = repository.rechercher(terme, PageRequest.of(numeroPage, taille, sort));

        // Si la page demandee depasse la derniere page (ex. apres un changement
        // de filtre), on retombe sur la derniere page disponible.
        if (resultat.getTotalPages() > 0 && numeroPage >= resultat.getTotalPages()) {
            Pageable derniere = PageRequest.of(resultat.getTotalPages() - 1, taille, sort);
            resultat = repository.rechercher(terme, derniere);
        }
        return resultat;
    }
}
