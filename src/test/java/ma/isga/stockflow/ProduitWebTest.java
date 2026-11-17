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
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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

    private Long atlasId;

    @BeforeEach
    void initialiser() {
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        atlasId = fournisseurs.save(atlas).getId();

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

    // ---------- Ajout d'un produit (US-06) ----------

    @Test
    @DisplayName("Le formulaire d'ajout est accessible et propose les fournisseurs")
    @WithMockUser(roles = "GESTIONNAIRE")
    void formulaireAjout() throws Exception {
        mvc.perform(get("/produits/nouveau"))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attributeExists("form", "fournisseurs"))
                .andExpect(content().string(containsString("Nouveau produit")))
                .andExpect(content().string(containsString("Choisir un fournisseur")));
    }

    @Test
    @DisplayName("Un prix negatif est refuse : le formulaire est reaffiche avec l'erreur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void prixNegatifRefuse() throws Exception {
        mvc.perform(post("/produits/nouveau").with(csrf())
                        .param("reference", "REF-100")
                        .param("nom", "Produit invalide")
                        .param("prix", "-5.00")
                        .param("stockActuel", "2")
                        .param("seuil", "1")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form", "prix"))
                .andExpect(content().string(containsString("Le prix doit etre strictement positif.")));
        assertThat(produits.count()).isEqualTo(25);
    }

    @Test
    @DisplayName("Une quantite et un seuil negatifs sont refuses")
    @WithMockUser(roles = "GESTIONNAIRE")
    void quantiteEtSeuilNegatifsRefuses() throws Exception {
        mvc.perform(post("/produits/nouveau").with(csrf())
                        .param("reference", "REF-101")
                        .param("nom", "Produit invalide")
                        .param("prix", "10.00")
                        .param("stockActuel", "-1")
                        .param("seuil", "-2")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "stockActuel", "seuil"));
        assertThat(produits.count()).isEqualTo(25);
    }

    @Test
    @DisplayName("Le fournisseur est obligatoire")
    @WithMockUser(roles = "GESTIONNAIRE")
    void fournisseurObligatoire() throws Exception {
        mvc.perform(post("/produits/nouveau").with(csrf())
                        .param("reference", "REF-102")
                        .param("nom", "Produit sans fournisseur")
                        .param("prix", "10.00")
                        .param("stockActuel", "1")
                        .param("seuil", "0"))
                .andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "fournisseurId"));
        assertThat(produits.count()).isEqualTo(25);
    }

    @Test
    @DisplayName("Une reference en double est refusee avec un message metier")
    @WithMockUser(roles = "GESTIONNAIRE")
    void referenceDupliqueeRefusee() throws Exception {
        mvc.perform(post("/produits/nouveau").with(csrf())
                        .param("reference", "ref-001")
                        .param("nom", "Produit duplique")
                        .param("prix", "10.00")
                        .param("stockActuel", "1")
                        .param("seuil", "0")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attribute("messageErreur",
                        org.hamcrest.Matchers.containsString("existe deja")));
        assertThat(produits.count()).isEqualTo(25);
    }

    @Test
    @DisplayName("Une creation valide redirige avec un message de confirmation")
    @WithMockUser(roles = "GESTIONNAIRE")
    void creationValide() throws Exception {
        mvc.perform(post("/produits/nouveau").with(csrf())
                        .param("reference", " REF-100 ")
                        .param("nom", " Nouveau produit ")
                        .param("description", "Description du produit")
                        .param("prix", "129.50")
                        .param("stockActuel", "5")
                        .param("seuil", "2")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageSucces",
                        org.hamcrest.Matchers.containsString("REF-100 cree avec succes")));

        assertThat(produits.existsByReferenceIgnoreCase("REF-100")).isTrue();
        Produit cree = produits.findAll().stream()
                .filter(p -> "REF-100".equals(p.getReference()))
                .findFirst().orElseThrow();
        assertThat(cree.getNom()).isEqualTo("Nouveau produit");
        assertThat(cree.getDescription()).isEqualTo("Description du produit");
        assertThat(cree.getPrix()).isEqualByComparingTo("129.50");
        assertThat(cree.getFournisseur().getId()).isEqualTo(atlasId);
    }

    @Test
    @DisplayName("Un POST sans jeton CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequis() throws Exception {
        // La protection CSRF est activee : la requete n'atteint pas le controleur.
        // Le projet renvoie son acces refuse habituel (/login?expiree), comme
        // dans FournisseurWebTest, au lieu d'un 403 brut.
        mvc.perform(post("/produits/nouveau")
                        .param("reference", "REF-999")
                        .param("nom", "Produit sans csrf")
                        .param("prix", "10.00")
                        .param("stockActuel", "1")
                        .param("seuil", "0")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expiree"));
        assertThat(produits.count()).isEqualTo(25);
        assertThat(produits.existsByReferenceIgnoreCase("REF-999")).isFalse();
    }
}
