package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.AlerteStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AlerteStockRepository extends JpaRepository<AlerteStock, Long> {

    Optional<AlerteStock> findByProduitIdAndResolueFalse(Long produitId);

    List<AlerteStock> findByProduitIdAndResolueFalseOrderByDateCreationDesc(Long produitId);
}