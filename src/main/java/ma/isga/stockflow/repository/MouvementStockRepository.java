package ma.isga.stockflow.repository;
import ma.isga.stockflow.model.MouvementStock;
import org.springframework.data.jpa.repository.JpaRepository;
public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long> {}
