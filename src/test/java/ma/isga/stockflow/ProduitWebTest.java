package ma.isga.stockflow;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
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
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.is;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests d'integration web de la liste des produits : acces par role,
 * recherche, pagination et rendu de la vue.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProduitWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    private Long atlasId;
    private Long premierProduitId;

    @BeforeEach
    void initialiser() {
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        atlasId = fournisseurs.save(atlas).getId();

        for (int i = 1; i <= 25; i++) {
            Produit p = produits.save(new Produit(
                    "REF-%03d".formatted(i),
                    "Produit %02d".formatted(i),
                    new BigDecimal("100.00"),
                    i,
                    10,
                    atlas));
            if (i == 1) {
                premierProduitId = p.getId();
            }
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

    // ---------- Modification d'un produit (US-07) ----------

    @Test
    @DisplayName("La liste propose un lien de modification pour chaque produit")
    @WithMockUser(roles = "GESTIONNAIRE")
    void lienModifierDansLaListe() throws Exception {
        mvc.perform(get("/produits"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(
                        "/produits/" + premierProduitId + "/modifier")))
                .andExpect(content().string(containsString("Modifier")));
    }

    @Test
    @DisplayName("Le formulaire de modification est pre-rempli et verrouille reference et stock")
    @WithMockUser(roles = "GESTIONNAIRE")
    void formulaireModificationPreRempli() throws Exception {
        mvc.perform(get("/produits/{id}/modifier", premierProduitId))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attributeExists("form", "fournisseurs"))
                .andExpect(model().attribute("form", hasProperty("reference", is("REF-001"))))
                .andExpect(model().attribute("form", hasProperty("stockActuel", is(1))))
                .andExpect(content().string(containsString("Modifier le produit")))
                .andExpect(content().string(containsString(
                        "La reference et la quantite en stock ne se modifient pas ici.")))
                .andExpect(content().string(containsString("Quantite en stock")))
                .andExpect(content().string(containsString(
                        "Modifiable uniquement via un mouvement de stock.")))
                .andExpect(content().string(containsString("Enregistrer")))
                .andExpect(content().string(containsString("readonly")))
                .andExpect(content().string(containsString(
                        "/produits/" + premierProduitId + "/modifier")));
    }

    @Test
    @DisplayName("Un produit inexistant en modification est signale puis redirige")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitInexistantRedirige() throws Exception {
        mvc.perform(get("/produits/{id}/modifier", 999_999L))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageErreur",
                        containsString("Produit introuvable")));
    }

    @Test
    @DisplayName("Une modification valide met a jour le produit avec un message de confirmation")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationValide() throws Exception {
        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-001")
                        .param("nom", " Produit modifie ")
                        .param("description", "Nouvelle description")
                        .param("prix", "199.50")
                        .param("stockActuel", "1")
                        .param("seuil", "3")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageSucces",
                        containsString("REF-001 mis a jour.")));

        Produit modifie = produits.findById(premierProduitId).orElseThrow();
        assertThat(modifie.getReference()).isEqualTo("REF-001");
        assertThat(modifie.getNom()).isEqualTo("Produit modifie");
        assertThat(modifie.getDescription()).isEqualTo("Nouvelle description");
        assertThat(modifie.getPrix()).isEqualByComparingTo("199.50");
        assertThat(modifie.getSeuil()).isEqualTo(3);
        assertThat(modifie.getStockActuel()).isEqualTo(1);
        assertThat(modifie.getFournisseur().getId()).isEqualTo(atlasId);
    }

    @Test
    @DisplayName("Une reference et un stock falsifies ne sont jamais enregistres")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationIgnoreChampsFalsifies() throws Exception {
        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-PIRATE")
                        .param("nom", "Produit modifie")
                        .param("prix", "150.00")
                        .param("stockActuel", "9999")
                        .param("seuil", "2")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"));

        Produit modifie = produits.findById(premierProduitId).orElseThrow();
        assertThat(modifie.getReference()).isEqualTo("REF-001");
        assertThat(modifie.getStockActuel()).isEqualTo(1);
        assertThat(produits.existsByReferenceIgnoreCase("REF-PIRATE")).isFalse();
    }

    @Test
    @DisplayName("Un prix invalide en modification reaffiche le formulaire avec l'erreur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationPrixInvalide() throws Exception {
        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-001")
                        .param("nom", "Produit invalide")
                        .param("prix", "0")
                        .param("stockActuel", "1")
                        .param("seuil", "2")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form", "prix"))
                .andExpect(content().string(containsString("Le prix doit etre strictement positif.")))
                .andExpect(content().string(containsString("Modifier le produit")));

        assertThat(produits.findById(premierProduitId).orElseThrow().getPrix())
                .isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Un seuil negatif et un fournisseur absent sont refuses en modification")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationSeuilEtFournisseurInvalides() throws Exception {
        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-001")
                        .param("nom", "Produit invalide")
                        .param("prix", "100.00")
                        .param("stockActuel", "1")
                        .param("seuil", "-1"))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form", "seuil", "fournisseurId"));
    }

    @Test
    @DisplayName("Changer vers un fournisseur archive est refuse en modification")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationFournisseurArchiveRefusee() throws Exception {
        Fournisseur ancien = new Fournisseur();
        ancien.setNom("Ancien Fournisseur");
        ancien.setEmail("ancien@stockflow.ma");
        ancien.setArchive(true);
        Long ancienId = fournisseurs.save(ancien).getId();

        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-001")
                        .param("nom", "Produit modifie")
                        .param("prix", "100.00")
                        .param("stockActuel", "1")
                        .param("seuil", "2")
                        .param("fournisseurId", ancienId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attribute("messageErreur", containsString("archive")));

        assertThat(produits.findById(premierProduitId).orElseThrow().getFournisseur().getId())
                .isEqualTo(atlasId);
    }

    @Test
    @DisplayName("Une modification sans jeton CSRF est rejetee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationCsrfRequise() throws Exception {
        mvc.perform(post("/produits/{id}/modifier", premierProduitId)
                        .param("reference", "REF-001")
                        .param("nom", "Sans csrf")
                        .param("prix", "10.00")
                        .param("stockActuel", "1")
                        .param("seuil", "0")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expiree"));

        assertThat(produits.findById(premierProduitId).orElseThrow().getNom())
                .isEqualTo("Produit 01");
    }

    @Test
    @DisplayName("Un visiteur anonyme ne peut pas ouvrir le formulaire de modification")
    void modificationAnonymeRedirige() throws Exception {
        mvc.perform(get("/produits/{id}/modifier", premierProduitId))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    // ---------- Archivage / reactivation (US-08) ----------

    @Test
    @DisplayName("La vue des archives est accessible et affiche un etat vide")
    @WithMockUser(roles = "GESTIONNAIRE")
    void vueArchives() throws Exception {
        mvc.perform(get("/produits").param("archives", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/liste"))
                .andExpect(model().attribute("archives", true))
                .andExpect(content().string(containsString("Voir les produits actifs")))
                .andExpect(content().string(containsString("Aucun produit archivé")));
    }

    @Test
    @DisplayName("Archiver avec CSRF : message, disparition de la liste, ligne conservee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void archiverAvecCsrf() throws Exception {
        mvc.perform(post("/produits/{id}/archiver", premierProduitId).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageSucces",
                        containsString("REF-001 archive. Son historique reste consultable.")));

        assertThat(produits.findById(premierProduitId).orElseThrow().isArchive()).isTrue();
        assertThat(produits.count()).isEqualTo(25);

        mvc.perform(get("/produits"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString(">REF-001</td>"))));
        mvc.perform(get("/produits").param("archives", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">REF-001</td>")))
                .andExpect(content().string(containsString("Réactiver")))
                .andExpect(content().string(containsString(
                        "/produits/" + premierProduitId + "/reactiver")));
    }

    @Test
    @DisplayName("Un POST d'archivage sans CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void archiverSansCsrf() throws Exception {
        mvc.perform(post("/produits/{id}/archiver", premierProduitId))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?expiree"));

        assertThat(produits.findById(premierProduitId).orElseThrow().isArchive()).isFalse();
    }

    @Test
    @DisplayName("Un visiteur anonyme ne peut pas archiver un produit")
    void archiverAnonymeRedirige() throws Exception {
        mvc.perform(post("/produits/{id}/archiver", premierProduitId).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        assertThat(produits.findById(premierProduitId).orElseThrow().isArchive()).isFalse();
    }

    @Test
    @DisplayName("Reactiver avec CSRF : le produit revient dans la liste active")
    @WithMockUser(roles = "GESTIONNAIRE")
    void reactiverAvecCsrf() throws Exception {
        Produit produit = produits.findById(premierProduitId).orElseThrow();
        produit.setArchive(true);
        produits.saveAndFlush(produit);

        mvc.perform(post("/produits/{id}/reactiver", premierProduitId).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageSucces", containsString("REF-001 reactive.")));

        assertThat(produits.findById(premierProduitId).orElseThrow().isArchive()).isFalse();
    }

    @Test
    @DisplayName("La recherche respecte le filtre actif / archives")
    @WithMockUser(roles = "GESTIONNAIRE")
    void rechercheRespecteLeFiltreArchives() throws Exception {
        Produit produit = produits.findById(premierProduitId).orElseThrow();
        produit.setArchive(true);
        produits.saveAndFlush(produit);

        mvc.perform(get("/produits").param("recherche", "REF-001"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("archives", false))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString(">REF-001</td>"))));
        mvc.perform(get("/produits").param("recherche", "REF-001").param("archives", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(">REF-001</td>")));
    }

    @Test
    @DisplayName("Un produit archive n'est plus modifiable, meme par URL directe")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationProduitArchiveRefusee() throws Exception {
        Produit produit = produits.findById(premierProduitId).orElseThrow();
        produit.setArchive(true);
        produits.saveAndFlush(produit);

        mvc.perform(get("/produits/{id}/modifier", premierProduitId))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageErreur", containsString("reactivez-le")));

        mvc.perform(post("/produits/{id}/modifier", premierProduitId).with(csrf())
                        .param("reference", "REF-001")
                        .param("nom", "Tentative de modification")
                        .param("prix", "100.00")
                        .param("stockActuel", "1")
                        .param("seuil", "2")
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/formulaire"))
                .andExpect(model().attribute("messageErreur", containsString("reactivez-le")));

        assertThat(produits.findById(premierProduitId).orElseThrow().getNom())
                .isEqualTo("Produit 01");
    }
}
