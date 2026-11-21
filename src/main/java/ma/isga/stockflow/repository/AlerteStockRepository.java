package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.AlerteStock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlerteStockRepository extends JpaRepository<AlerteStock, Long> {

    Optional<AlerteStock> findByProduitIdAndResolueFalse(Long produitId);

    List<AlerteStock> findByProduitIdAndResolueFalseOrderByDateCreationDesc(Long produitId);

    // ---------- Consultation et export (SAD-43 / US-35) ----------

    /**
     * Alertes filtrees par statut, les plus recentes d'abord.
     *
     * <p>{@code resolue} a null retourne toutes les alertes. Le produit est
     * charge avec la requete : chaque ligne exportee lit sa reference et son
     * nom, ce qui provoquerait sinon une requete par alerte (N+1).</p>
     *
     * @param resolue true = resolues, false = actives, null = toutes
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "produit")
    @org.springframework.data.jpa.repository.Query("""
            select a from AlerteStock a
            where (:resolue is null or a.resolue = :resolue)
            order by a.dateCreation desc, a.id desc
            """)
    List<AlerteStock> rechercher(
            @org.springframework.data.repository.query.Param("resolue") Boolean resolue);

    /** Nombre d'alertes encore actives, pour les indicateurs. */
    long countByResolueFalse();
    /**
     * Toutes les alertes encore actives (SAD-48).
     *
     * <p>Le produit est charge avec la requete : la reconciliation compare
     * chaque alerte a l'etat de son produit, et sans cela chaque ligne
     * declencherait une requete supplementaire.</p>
     */
    @EntityGraph(attributePaths = "produit")
    List<AlerteStock> findByResolueFalse();
}
