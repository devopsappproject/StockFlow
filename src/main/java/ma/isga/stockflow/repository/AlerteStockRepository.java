package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.AlerteStock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlerteStockRepository extends JpaRepository<AlerteStock, Long> {

    Optional<AlerteStock> findByProduitIdAndResolueFalse(Long produitId);

    List<AlerteStock> findByProduitIdAndResolueFalseOrderByDateCreationDesc(Long produitId);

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
