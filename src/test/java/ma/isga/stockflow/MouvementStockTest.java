package ma.isga.stockflow;

import java.math.BigDecimal;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.MouvementStockService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
class MouvementStockTest {
    @Autowired ProduitRepository produits;
    @Autowired MouvementStockRepository mouvements;
    @Autowired AlerteStockRepository alertes;
    @Autowired MouvementStockService service;

    @Test void entreeSortieEtStockInsuffisant() {
        var produit = produits.save(new Produit("STOCK-TEST", "Article", BigDecimal.TEN, 10, 5, null));
        service.enregistrer(produit.getId(), 3, "Livraison", "gestionnaire");
        assertThat(produit.getStockActuel()).isEqualTo(13);
        assertThat(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId())).isEmpty();

        service.sortir(produit.getId(), 9, "Vente", "gestionnaire");
        assertThat(produit.getStockActuel()).isEqualTo(4);
        var actives = alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId());
        assertThat(actives).hasSize(1);
        assertThat(actives.get(0)).satisfies(a -> {
            assertThat(a.getMessage()).contains("STOCK-TEST", "Article", "stock actuel 4", "seuil 5");
            assertThat(a.getStockActuel()).isEqualTo(4);
            assertThat(a.getSeuil()).isEqualTo(5);
        });

        assertThatThrownBy(() -> service.sortir(produit.getId(), 5, "", "gestionnaire"))
                .isInstanceOf(MetierException.class);
        assertThat(produit.getStockActuel()).isEqualTo(4);
        assertThat(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId())).isNotEmpty();
        assertThat(mouvements.findAll()).hasSize(2).allSatisfy(m -> {
            assertThat(m.getDate()).isNotNull();
            assertThat(m.getUtilisateur()).isEqualTo("gestionnaire");
        });
    }

    @Test void quantiteNulleRefusee() {
        assertThatThrownBy(() -> service.enregistrer(1L, 0, "", "gestionnaire"))
                .isInstanceOf(MetierException.class);
    }
}
