package ma.isga.stockflow;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ma.isga.stockflow.model.*;
import ma.isga.stockflow.repository.*;
import ma.isga.stockflow.service.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SortieHistoriqueTest {
    @Autowired StockService stock;
    @Autowired HistoriqueService historique;
    @Autowired ProduitRepository produits;
    @Autowired FournisseurRepository fournisseurs;
    @Autowired MouvementRepository mouvements;
    @Autowired AlerteStockRepository alertes;
    @Autowired MockMvc mvc;

    private Produit produit() {
        Fournisseur fournisseur = new Fournisseur();
        fournisseur.setNom("Fournisseur test");
        fournisseur.setEmail("test@example.com");
        fournisseurs.save(fournisseur);
        Produit produit = new Produit();
        produit.setNom("Produit test");
        produit.setFournisseur(fournisseur);
        produit.setStock(10);
        produit.setSeuilAlerte(5);
        return produits.save(produit);
    }

    @Test
    void sortieVerifieSeuilSansDupliquerAlerte() {
        Produit produit = produit();
        stock.enregistrer(produit.getId(), 5, "SORTIE", "Vente", "anass");
        stock.enregistrer(produit.getId(), 1, "SORTIE", "Consommation", "anass");
        assertThat(produit.getStock()).isEqualTo(4);
        assertThat(alertes.count()).isEqualTo(1);
        assertThat(mouvements.findAll())
                .hasSize(2)
                .allSatisfy(
                        m -> {
                            assertThat(m.getType()).isEqualTo("SORTIE");
                            assertThat(m.getQuantite()).isNegative();
                            assertThat(m.getUtilisateur()).isEqualTo("anass");
                            assertThat(m.getDate()).isNotNull();
                        });
    }

    @Test
    void sortieRefuseeSansEffet() {
        Produit produit = produit();
        for (long quantite : new long[] {0, -1, 11}) {
            assertThatThrownBy(
                            () ->
                                    stock.enregistrer(
                                            produit.getId(), quantite, "SORTIE", "Vente", "anass"))
                    .isInstanceOf(MetierException.class);
        }
        assertThat(produit.getStock()).isEqualTo(10);
        assertThat(mouvements.count()).isZero();
        assertThat(alertes.count()).isZero();
    }

    @Test
    void filtresCombinesEtTriDecroissant() {
        Produit produit = produit();
        stock.enregistrer(produit.getId(), 2, "ENTREE", "Livraison", "autre");
        stock.enregistrer(produit.getId(), 3, "SORTIE", "Vente", "anass");
        LocalDate aujourdHui = LocalDate.now(HistoriqueService.ZONE);
        var resultat =
                historique.rechercher(
                        produit.getId(), "SORTIE", aujourdHui, aujourdHui, "anass", 0);
        assertThat(resultat.getContent())
                .singleElement()
                .satisfies(m -> assertThat(m.getQuantite()).isEqualTo(-3));
        assertThat(historique.rechercher(null, "", null, null, "", 0).getContent())
                .extracting(Mouvement::getId)
                .isSortedAccordingTo(java.util.Comparator.reverseOrder());
        assertThat(
                        historique.rechercher(
                                produit.getId(),
                                "SORTIE",
                                aujourdHui.plusDays(1),
                                null,
                                "anass",
                                0))
                .isEmpty();
        assertThatThrownBy(
                        () ->
                                historique.rechercher(
                                        null, "", aujourdHui, aujourdHui.minusDays(1), "", 0))
                .isInstanceOf(MetierException.class);
    }

    @Test
    @WithMockUser(roles = "GESTIONNAIRE")
    void historiqueAfficheEtInterditLesModifications() throws Exception {
        Produit produit = produit();
        stock.enregistrer(produit.getId(), 2, "SORTIE", "Vente", "anass");
        mvc.perform(get("/stock/historique"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Vente")));
        mvc.perform(post("/stock/historique").with(csrf()))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete("/stock/historique").with(csrf()))
                .andExpect(status().isMethodNotAllowed());
        assertThat(mouvements.count()).isEqualTo(1);
    }
}
