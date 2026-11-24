package ma.isga.stockflow;

import java.math.BigDecimal;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.MouvementStockService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.*;

@Tag("integration")
@AutoConfigureMockMvc
@SpringBootTest
@Transactional
class MouvementStockTest {
    @Autowired MockMvc mvc;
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

    @Test
    @WithMockUser(username="anass", roles="GESTIONNAIRE")
    void formulairesEtSoumissions() throws Exception {
        var produit = produits.saveAndFlush(new Produit("WEB-STOCK", "Article été", BigDecimal.TEN, 10, 5, null));
        for (String operation : new String[]{"entree", "sortie"}) {
            mvc.perform(get("/stock/" + operation))
                    .andExpect(status().isOk())
                    .andExpect(view().name("stock/mouvement"));
            mvc.perform(post("/stock/" + operation)
                            .with(csrf())
                            .param("produitId", produit.getId().toString()).param("quantite", "3")
                            .param("motif", "Réception été"))
                    .andExpect(redirectedUrl("/stock/" + operation))
                    .andExpect(flash().attributeExists("messageSucces"));
        }
        assertThat(produit.getStockActuel()).isEqualTo(10);
        assertThat(mouvements.findAll()).hasSize(2).allSatisfy(m -> {
            assertThat(m.getUtilisateur()).isEqualTo("anass");
            assertThat(m.getMotif()).isEqualTo("Réception été");
            assertThat(m.getDate()).isNotNull();
        });
    }

    @Test
    @WithMockUser(roles="GESTIONNAIRE")
    void formulaireRefuseSansModifierLeStock() throws Exception {
        var produit = produits.saveAndFlush(new Produit("WEB-REFUS", "Article", BigDecimal.TEN, 2, 5, null));
        for (String[] valeurs : new String[][]{{"3", "Vente"}, {"0", "Vente"}, {"1", " "}}) {
            mvc.perform(post("/stock/sortie")
                            .with(csrf())
                            .param("produitId", produit.getId().toString()).param("quantite", valeurs[0])
                            .param("motif", valeurs[1]))
                    .andExpect(redirectedUrl("/stock/sortie"))
                    .andExpect(flash().attributeExists("messageErreur"));
        }
        assertThat(produit.getStockActuel()).isEqualTo(2);
        assertThat(mouvements.count()).isZero();
    }

    @Test void reapprovisionnementPuisNouvelleRuptureConserventLhistorique() {
        var produit = produits.saveAndFlush(new Produit("CYCLE-ALERTE", "Article", BigDecimal.TEN, 10, 5, null));
        service.sortir(produit.getId(), 5, "Vente", "anass");
        var initiale = alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId()).get(0);
        service.enregistrer(produit.getId(), 1, "Réapprovisionnement", "anass");
        assertThat(initiale.isResolue()).isTrue();
        assertThat(initiale.getDateResolution()).isNotNull();
        assertThat(initiale.getStockActuel()).isEqualTo(5);
        assertThat(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId())).isEmpty();
        service.sortir(produit.getId(), 1, "Vente", "anass");
        var actives = alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId());
        assertThat(actives).hasSize(1);
        assertThat(actives.get(0).getId()).isNotEqualTo(initiale.getId());
        assertThat(alertes.count()).isEqualTo(2);
    }

    @Test void quantiteNulleRefusee() {
        assertThatThrownBy(() -> service.enregistrer(1L, 0, "", "gestionnaire"))
                .isInstanceOf(MetierException.class);
    }
}
