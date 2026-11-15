package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.AlerteStock;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AlerteStockRepository extends JpaRepository<AlerteStock, Long> {
    boolean existsByProduitIdAndResolueFalse(Long produitId);
}
