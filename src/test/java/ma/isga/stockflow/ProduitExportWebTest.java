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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests d'integration web de l'export CSV des produits (SAD-38).
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProduitExportWebTest {

    /** Route et en-tetes attendus, verifies pour les deux roles autorises. */
    private static final String CHEMIN_EXPORT = "/produits/export.csv";
    private static final String EN_TETE_CSV =
            "Reference;Nom;Fournisseur;Prix;Stock actuel;Seuil;Sous le seuil;Statut";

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
        Fournisseur enregistre = fournisseurs.save(atlas);

        Produit clavier = new Produit("REF-001", "Clavier mecanique",
                new BigDecimal("349.90"), 42, 10, enregistre);
        produits.save(clavier);

        Produit souris = new Produit("REF-002", "Souris optique",
                new BigDecimal("99.00"), 5, 10, enregistre);
        produits.save(souris);

        Produit ancien = new Produit("REF-003", "Vieux clavier",
                new BigDecimal("49.00"), 1, 10, enregistre);
        ancien.setArchive(true);
        produits.save(ancien);

        produits.save(new Produit("REF-004", "Écran accentué",
                new BigDecimal("299.00"), 2, 10, enregistre));
        produits.save(new Produit("REF-005", "=SUM(1)",
                new BigDecimal("10.00"), 1, 10, enregistre));
    }

    @Test
    @DisplayName("Un visiteur anonyme est redirige vers la connexion")
    void anonymeRedirige() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("Un gestionnaire telecharge un CSV UTF-8 avec un nom de fichier date")
    @WithMockUser(roles = "GESTIONNAIRE")
    void gestionnairePeutExporter() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition",
                        matchesPattern("attachment; filename=\"produits-\\d{8}\\.csv\"")))
                .andExpect(content().string(containsString("\uFEFF" + EN_TETE_CSV)))
                .andExpect(content().string(containsString("REF-001;Clavier mecanique")))
                .andExpect(content().string(not(containsString("REF-003"))));
    }

    @Test
    @DisplayName("Un administrateur peut egalement exporter")
    @WithMockUser(roles = "ADMINISTRATEUR")
    void administrateurPeutExporter() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(EN_TETE_CSV)));
    }

    @Test
    @DisplayName("La recherche filtre le contenu du fichier")
    @WithMockUser(roles = "GESTIONNAIRE")
    void rechercheFiltreLeCsv() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT).param("recherche", "souris"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("REF-002;Souris optique")))
                .andExpect(content().string(not(containsString("REF-001"))));
    }

    @Test
    @DisplayName("Le filtre archives exporte uniquement les produits archives")
    @WithMockUser(roles = "GESTIONNAIRE")
    void archivesFiltreLeCsv() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT).param("archives", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("REF-003;Vieux clavier")))
                .andExpect(content().string(not(containsString("REF-001"))))
                .andExpect(content().string(containsString(";Archive\r\n")));
    }

    @Test
    @DisplayName("Le tri et le sens sont ceux de la liste")
    @WithMockUser(roles = "GESTIONNAIRE")
    void triApplique() throws Exception {
        String csv = mvc.perform(get(CHEMIN_EXPORT).param("tri", "prix").param("sens", "desc"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(csv.indexOf("REF-001")).isLessThan(csv.indexOf("REF-002"));
    }

    @Test
    @DisplayName("Les accents sont conserves et aucune valeur ne devient une formule Excel")
    @WithMockUser(roles = "GESTIONNAIRE")
    void accentsEtAbsenceDeFormule() throws Exception {
        String csv = mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("REF-004;Écran accentué;")))
                .andExpect(content().string(containsString("REF-005;'=SUM(1)")))
                .andExpect(content().string(not(containsString(";=SUM(1)"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(csv).contains("\r\n").contains(";");
    }

    @Test
    @DisplayName("La liste des produits propose le bouton 'Exporter en CSV' avec les filtres actifs")
    @WithMockUser(roles = "GESTIONNAIRE")
    void boutonDansLaListe() throws Exception {
        mvc.perform(get("/produits").param("recherche", "clavier").param("archives", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Exporter en CSV")))
                .andExpect(content().string(containsString("/produits/export.csv")))
                .andExpect(content().string(containsString("recherche=clavier")))
                .andExpect(content().string(containsString("archives=true")));
    }
}
