package ma.isga.stockflow;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests d'integration web de la liste des produits : acces par role,
 * recherche, pagination et rendu de la vue.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProduitWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    @BeforeEach
    void initialiser() {
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        fournisseurs.save(atlas);

        for (int i = 1; i <= 25; i++) {
            produits.save(new Produit(
                    "REF-%03d".formatted(i),
                    "Produit %02d".formatted(i),
                    new BigDecimal("100.00"),
                    i,
                    10,
                    atlas));
        }
    }

    @Test
    @DisplayName("Un visiteur anonyme est redirige vers la connexion")
    void anonymeRedirige() throws Exception {
        mvc.perform(get("/produits")).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("Un gestionnaire accede a la liste des produits")
    @WithMockUser(roles = "GESTIONNAIRE")
    void gestionnaireAutorise() throws Exception {
        mvc.perform(get("/produits"))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/liste"))
                .andExpect(model().attributeExists("pageProduits", "produits", "numerosPage"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Produits")));
    }

    @Test
    @DisplayName("Un administrateur accede a la liste des produits")
    @WithMockUser(roles = "ADMINISTRATEUR")
    void administrateurAutorise() throws Exception {
        mvc.perform(get("/produits"))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/liste"));
    }

    @Test
    @DisplayName("La recherche par nom filtre les resultats")
    @WithMockUser(roles = "GESTIONNAIRE")
    void rechercheFiltreLesResultats() throws Exception {
        mvc.perform(get("/produits").param("recherche", "Produit 07"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Produit 07")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Produit 08"))));
    }

    @Test
    @DisplayName("La pagination respecte la taille demandee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void paginationRespecteLaTaille() throws Exception {
        MvcResult resultat = mvc.perform(get("/produits").param("size", "10"))
                .andExpect(status().isOk())
                .andReturn();

        Page<?> page = (Page<?>) resultat.getModelAndView().getModel().get("pageProduits");
        assertThat(page.getContent()).hasSize(10);
        assertThat(page.getTotalElements()).isEqualTo(25);
        assertThat(page.getTotalPages()).isEqualTo(3);
    }
}
