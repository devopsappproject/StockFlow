package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.StatutCommande;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CommandeRepository extends JpaRepository<Commande, Long> {

    List<Commande> findByFournisseurIdOrderByIdDesc(Long fournisseurId);

    boolean existsByNumero(String numero);

    @EntityGraph(attributePaths = "fournisseur")
    @Query("""
            select c from Commande c
            where (:statut is null or c.statut = :statut)
              and (:fournisseurId is null or c.fournisseur.id = :fournisseurId)
              and (:debut is null or c.dateCommande >= :debut)
              and (:fin is null or c.dateCommande <= :fin)
            """)
    List<Commande> filtrer(@Param("statut") StatutCommande statut,
                           @Param("fournisseurId") Long fournisseurId,
                           @Param("debut") LocalDate debut,
                           @Param("fin") LocalDate fin,
                           Sort sort);

    @EntityGraph(attributePaths = {"fournisseur", "lignes"})
    @Query("""
            select distinct c from Commande c
            where (:statut is null or c.statut = :statut)
              and (:fournisseurId is null or c.fournisseur.id = :fournisseurId)
              and (:debut is null or c.dateCommande >= :debut)
              and (:fin is null or c.dateCommande <= :fin)
            """)
    List<Commande> filtrerPourExport(@Param("statut") StatutCommande statut,
                                     @Param("fournisseurId") Long fournisseurId,
                                     @Param("debut") LocalDate debut,
                                     @Param("fin") LocalDate fin,
                                     Sort sort);

    @EntityGraph(attributePaths = {"fournisseur", "lignes", "lignes.produit"})
    Optional<Commande> findDetailById(Long id);

    // ---------- Tableau de bord (SAD-28) ----------

    /** Commandes en cours : ni livrees, ni annulees. */
    @Query("select count(c) from Commande c where c.statut in (ma.isga.stockflow.model.StatutCommande.EN_ATTENTE, ma.isga.stockflow.model.StatutCommande.VALIDEE)")
    long compterEnCours();

    /** Commandes par statut, pour detailler le chiffre des commandes ouvertes. */
    long countByStatut(ma.isga.stockflow.model.StatutCommande statut);

    /** Dernieres commandes, fournisseur charge pour l'affichage. */
    @EntityGraph(attributePaths = "fournisseur")
    @Query("select c from Commande c order by c.dateCommande desc, c.id desc")
    List<Commande> recentes(Pageable pageable);
}
