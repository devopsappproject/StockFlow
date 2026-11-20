package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.MouvementStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Acces aux mouvements de stock.
 *
 * La fiche produit (US-10) n'affiche que les 10 mouvements les plus recents :
 * la limite et le tri sont appliques par la base, jamais en memoire.
 * L'index {@code idx_mouvement_produit_date} (voir {@link MouvementStock})
 * couvre exactement cette requete.
 */
public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<MouvementStock> {

    /** Les 10 derniers mouvements d'un produit, du plus recent au plus ancien. */
    List<MouvementStock> findTop10ByProduitIdOrderByDateDesc(Long produitId);
}
