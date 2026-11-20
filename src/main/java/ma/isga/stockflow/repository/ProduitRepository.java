package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Produit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Acces aux donnees des produits.
 *
 * La recherche est deleguee a la base (requete paginee) : aucun filtrage ni
 * tri en memoire, ce qui garantit un temps de reponse stable meme sur un
 * grand volume. Le fournisseur est charge avec la requete (EntityGraph) pour
 * eviter le probleme N+1 a l'affichage.
 */
public interface ProduitRepository extends JpaRepository<Produit, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Produit p where p.id = :id")
    java.util.Optional<Produit> verrouiller(@Param("id") Long id);

    /** Produits actifs, proposes dans les nouvelles commandes (US-18). */
    List<Produit> findByArchiveFalseOrderByNomAsc();

    List<Produit> findByFournisseurIdOrderByNomAsc(Long fournisseurId);

    List<Produit> findByFournisseurIdAndArchiveFalseOrderByNomAsc(Long fournisseurId);

    /** Utilise en modification : un produit deja commande peut etre archive (US-19). */
    Optional<Produit> findByIdAndFournisseurId(Long id, Long fournisseurId);

    /** Unicite de la reference, sans tenir compte de la casse (US-06). */
    boolean existsByReferenceIgnoreCase(String reference);

    /**
     * Charge un produit avec son fournisseur. Open-in-view etant desactive,
     * le formulaire de modification a besoin du fournisseur des la requete
     * (US-07).
     */
    @EntityGraph(attributePaths = "fournisseur")
    @Query("select p from Produit p where p.id = :id")
    Optional<Produit> findWithFournisseurById(@Param("id") Long id);


    /**
     * Recherche paginee par nom, reference ou fournisseur, sur un seul etat
     * (actifs ou archives). Le filtre d'etat porte sur toutes les branches de
     * la recherche, y compris tri et pagination : les deux listes ne se
     * melangent jamais.
     *
     * @param q        terme de recherche (chaine vide = tous les produits)
     * @param archive  false = produits actifs, true = produits archives
     * @param pageable pagination et tri
     */
    @EntityGraph(attributePaths = "fournisseur")
    @Query("""
            select p from Produit p
            left join p.fournisseur f
            where p.archive = :archive
              and (lower(p.nom) like lower(concat('%', :q, '%'))
                or lower(p.reference) like lower(concat('%', :q, '%'))
                or lower(f.nom) like lower(concat('%', :q, '%')))
            """)
    Page<Produit> rechercher(@Param("q") String q, @Param("archive") boolean archive,
                             Pageable pageable);

    /**
     * Meme recherche que {@link #rechercher(String, boolean, Pageable)}, mais
     * sans pagination : utilisee par l'export CSV (SAD-38) pour exporter
     * exactement les produits correspondant aux filtres actifs.
     *
     * <p>Le {@link EntityGraph} charge le fournisseur avec la requete pour
     * eviter le probleme N+1 : chaque ligne exportee lit le nom du
     * fournisseur.</p>
     *
     * @param archive false = produits actifs, true = produits archives
     * @param q       terme de recherche (chaine vide = tous les produits)
     * @param sort    tri applique (colonnes validated par le service)
     */
    @EntityGraph(attributePaths = "fournisseur")
    @Query("""
            select p from Produit p
            left join p.fournisseur f
            where p.archive = :archive
              and (lower(p.nom) like lower(concat('%', :q, '%'))
                or lower(p.reference) like lower(concat('%', :q, '%'))
                or lower(f.nom) like lower(concat('%', :q, '%')))
            """)
    List<Produit> rechercherTous(@Param("archive") boolean archive,
                                 @Param("q") String q, Sort sort);

    // ---------- Tableau de bord (SAD-28) ----------

    /** Nombre de produits actifs (non archives). */
    long countByArchiveFalse();

    /** Nombre de produits actifs sous leur seuil de reapprovisionnement. */
    @Query("select count(p) from Produit p where p.archive = false and p.stockActuel <= p.seuil")
    long compterSousSeuil();

    /** Valeur totale du stock detenu, au prix de vente. */
    @Query("select coalesce(sum(p.prix * p.stockActuel), 0) from Produit p where p.archive = false")
    java.math.BigDecimal valeurTotaleDuStock();

    /**
     * Produits actifs en rupture ou sous le seuil, les ruptures d'abord.
     * Le fournisseur est charge avec la requete : il est affiche sur chaque
     * ligne pour pouvoir commander immediatement.
     */
    @EntityGraph(attributePaths = "fournisseur")
    @Query("""
            select p from Produit p
            where p.archive = false and p.stockActuel <= p.seuil
            order by p.stockActuel asc, p.nom asc
            """)
    List<Produit> produitsAReapprovisionner(Pageable pageable);
}
