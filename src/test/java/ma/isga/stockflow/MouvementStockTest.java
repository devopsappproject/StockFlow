package ma.isga.stockflow;

import java.math.BigDecimal;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
@RecordApplicationEvents
class MouvementStockTest {
    @Autowired ProduitRepository produits;
    @Autowired MouvementStockRepository mouvements;
    @Autowired MouvementStockService service;
    @Autowired ApplicationEvents events;

    @Test void entreeSortieEtStockInsuffisant() {
        var produit = produits.save(new Produit("STOCK-TEST", "Article", BigDecimal.TEN, 10, 5, null));
        service.enregistrer(produit.getId(), 3, "Livraison", "gestionnaire");
        assertThat(produit.getStockActuel()).isEqualTo(13);
        service.sortir(produit.getId(), 9, "Vente", "gestionnaire");
        assertThat(produit.getStockActuel()).isEqualTo(4);
        assertThat(events.stream(SeuilStockVerifie.class)).singleElement()
                .satisfies(e -> assertThat(e.sousSeuil()).isTrue());
        assertThatThrownBy(() -> service.sortir(produit.getId(), 5, "", "gestionnaire"))
                .isInstanceOf(MetierException.class);
        assertThat(produit.getStockActuel()).isEqualTo(4);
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
