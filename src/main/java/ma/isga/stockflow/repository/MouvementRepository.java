package ma.isga.stockflow.repository;
import ma.isga.stockflow.model.Mouvement;
import org.springframework.data.jpa.repository.JpaRepository;
public interface MouvementRepository extends JpaRepository<Mouvement, Long> {
    
}
