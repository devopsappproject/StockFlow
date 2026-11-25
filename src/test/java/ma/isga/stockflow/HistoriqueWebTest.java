package ma.isga.stockflow;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.HistoriqueService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

@Tag("integration")
@SpringBootTest
@Transactional
@AutoConfigureMockMvc
class HistoriqueWebTest {
    @Autowired MockMvc mvc;
    @Autowired ProduitRepository produits;
    @Autowired MouvementStockRepository mouvements;
    @Autowired HistoriqueService historique;

    @Test @WithMockUser(roles="GESTIONNAIRE")
    void filtresEtOrdreChronologique() throws Exception {
        var produit = produits.saveAndFlush(new Produit(
                "HIST-TEST", "Article", BigDecimal.TEN, 10, 5, null));
        var autre = produits.saveAndFlush(new Produit(
                "HIST-AUTRE", "Autre", BigDecimal.TEN, 10, 5, null));
        var ancien = new MouvementStock(produit, 3, "ENTREE", "Livraison", "anass");
        var recent = new MouvementStock(produit, -1, "SORTIE", "Vente", "anass");
        ReflectionTestUtils.setField(ancien, "date", Instant.parse("2026-11-20T09:00:00Z"));
        ReflectionTestUtils.setField(recent, "date", Instant.parse("2026-11-20T10:00:00Z"));
        mouvements.saveAllAndFlush(List.of(ancien, recent,
                new MouvementStock(autre, 1, "ENTREE", "Autre", "wissal")));
        var jour = LocalDate.of(2026, 11, 20);
        assertThat(historique.rechercher(produit.getId(), "", jour, jour, "anass", 0).getContent())
                .extracting(MouvementStock::getId)
                .containsExactly(recent.getId(), ancien.getId());
        var reponse = mvc.perform(get("/stock/historique").param("produitId", produit.getId().toString())
                        .param("type", "ENTREE").param("utilisateur", "anass")
                        .param("debut", "2026-11-20").param("fin", "2026-11-20"))
                .andExpect(status().isOk()).andReturn();
        var resultat = (Page<?>) reponse.getModelAndView().getModel().get("resultat");
        assertThat(resultat.getContent()).hasSize(1);
        assertThat(resultat.getContent().get(0)).isEqualTo(ancien);
    }

    @Test @WithMockUser(roles="GESTIONNAIRE")
    void consultationEtDatesInvalides() throws Exception {
        mvc.perform(get("/stock/historique").param("type","ENTREE").param("utilisateur","admin"))
                .andExpect(status().isOk()).andExpect(model().attributeExists("resultat"));
        mvc.perform(get("/stock/historique").param("debut","2026-11-21").param("fin","2026-11-20"))
                .andExpect(status().isOk()).andExpect(model().attributeExists("messageErreur"));
        mvc.perform(post("/stock/historique").with(csrf())).andExpect(status().isMethodNotAllowed());
    }
    @Test
    void connexionObligatoire() throws Exception {
        mvc.perform(get("/stock/historique")).andExpect(status().is3xxRedirection());
    }
}
