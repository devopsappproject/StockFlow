package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.StatutCommande;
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
}