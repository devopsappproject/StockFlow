package ma.isga.stockflow;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Tests web de la fiche detaillee d'un produit (US-10 / SAD-10) :
 * rendu des informations, seuil, mouvements, etats vides et acces.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProduitFicheWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private MouvementStockRepository mouvements;

    private Long produitId;
    private Long produitSousSeuilId;
    private Long produitArchiveId;

    @BeforeEach
    void initialiser() {
        mouvements.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        fournisseurs.save(atlas);

        produitId = creerProduit("REF-001", "Clavier mecanique", "349.90", 42, 10,
                "Clavier retro-eclaire", false).getId();
        produitSousSeuilId = creerProduit("REF-002", "Souris optique", "99.00", 3, 10,
                null, false).getId();
        produitArchiveId = creerProduit("REF-003", "Ecran archive", "899.00", 8, 5,
                "Ancien ecran", true).getId();
    }

    private Produit creerProduit(String reference, String nom, String prix,
                                 int stock, int seuil, String description, boolean archive) {
        Produit p = new Produit(reference, nom, new BigDecimal(prix), stock, seuil,
                fournisseurs.findAll().get(0));
        p.setDescription(description);
        p.setArchive(archive);
        return produits.save(p);
    }

    @Test
    @DisplayName("La fiche affiche toutes les informations du produit et son fournisseur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void ficheAfficheToutesLesInformations() throws Exception {
        mvc.perform(get("/produits/{id}", produitId))
                .andExpect(status().isOk())
                .andExpect(view().name("produits/fiche"))
                .andExpect(model().attribute("pageActive", "produits"))
                .andExpect(model().attributeExists("produit", "mouvements", "alertes"))
                .andExpect(content().string(containsString("REF-001")))
                .andExpect(content().string(containsString("Clavier mecanique")))
                .andExpect(content().string(containsString("Atlas Fournitures")))
                .andExpect(content().string(containsString("349,90 MAD")))
                .andExpect(content().string(containsString("695,80 MAD")))
                .andExpect(content().string(containsString("Clavier retro-eclaire")))
                .andExpect(content().string(containsString("Informations")))
                .andExpect(content().string(containsString(">Normal")))
                .andExpect(content().string(containsString("Aucune alerte active.")))
                .andExpect(content().string(containsString("Aucun mouvement enregistré")))
                .andExpect(content().string(containsString(
                        "L’historique complet sera disponible avec les mouvements de stock.")))
                .andExpect(content().string(containsString("Retour à la liste")));
    }

    @Test
    @DisplayName("Un produit sous le seuil affiche le badge et le bandeau d'avertissement")
    @WithMockUser(roles = "ADMINISTRATEUR")
    void produitSousSeuilAfficheAvertissement() throws Exception {
        mvc.perform(get("/produits/{id}", produitSousSeuilId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Sous le seuil")))
                .andExpect(content().string(containsString("alert-warning")))
                .andExpect(content().string(containsString("Stock sous le seuil d’alerte")));
    }

    @Test
    @DisplayName("Les 10 derniers mouvements sont affiches du plus recent au plus ancien")
    @WithMockUser(roles = "GESTIONNAIRE")
    void dixDerniersMouvementsTries() throws Exception {
        Produit produit = produits.findById(produitId).orElseThrow();
        for (int jour = 1; jour <= 12; jour++) {
            MouvementStock mouvement = new MouvementStock(
                    produit, jour, jour % 2 == 0 ? "SORTIE" : "ENTREE",
                    "Motif %02d".formatted(jour), "gestionnaire");
            ReflectionTestUtils.setField(mouvement, "date",
                    Instant.parse("2026-01-%02dT10:00:00Z".formatted(jour)));
            mouvements.saveAndFlush(mouvement);
        }

        MvcResult resultat = mvc.perform(get("/produits/{id}", produitId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Motif 12")))
                .andExpect(content().string(not(containsString("Motif 01"))))
                .andExpect(content().string(matchesPattern("(?s).*\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}.*")))
                .andExpect(content().string(containsString("ENTREE")))
                .andExpect(content().string(containsString("SORTIE")))
                .andExpect(content().string(containsString("gestionnaire")))
                .andReturn();

        @SuppressWarnings("unchecked")
        List<MouvementStock> affiches =
                (List<MouvementStock>) resultat.getModelAndView().getModel().get("mouvements");
        assertThat(affiches).hasSize(10);
        assertThat(affiches.get(0).getMotif()).isEqualTo("Motif 12");
        assertThat(affiches.get(9).getMotif()).isEqualTo("Motif 03");
    }

    @Test
    @DisplayName("Un produit archive reste consultable, sans bouton Modifier")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitArchiveConsultable() throws Exception {
        mvc.perform(get("/produits/{id}", produitArchiveId))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ecran archive")))
                .andExpect(content().string(containsString("Archivé")))
                .andExpect(content().string(containsString("Réactiver")))
                .andExpect(content().string(not(containsString(
                        "/produits/" + produitArchiveId + "/modifier"))));
    }

    @Test
    @DisplayName("Un identifiant inconnu affiche un flash et redirige vers la liste")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitIntrouvableRedirige() throws Exception {
        mvc.perform(get("/produits/{id}", 999_999L))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/produits"))
                .andExpect(flash().attribute("messageErreur", containsString("Produit introuvable.")));
    }

    @Test
    @DisplayName("Un visiteur anonyme est redirige vers la connexion")
    void anonymeRedirigeVersLogin() throws Exception {
        mvc.perform(get("/produits/{id}", produitId))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("La liste des produits mene a la fiche via le nom et le bouton Voir")
    @WithMockUser(roles = "GESTIONNAIRE")
    void listeLienVersLaFiche() throws Exception {
        mvc.perform(get("/produits"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/produits/" + produitId)))
                .andExpect(content().string(containsString("Voir")));
    }
}
