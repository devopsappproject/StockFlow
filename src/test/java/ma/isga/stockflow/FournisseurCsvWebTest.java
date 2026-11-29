package ma.isga.stockflow;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.FournisseurRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests d'integration de l'annuaire fournisseurs et de son export CSV (SAD-39) :
 * format Excel (BOM, point-virgule, accents), filtre, tri, securite et acces.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FournisseurCsvWebTest {

    private static final String CHEMIN_EXPORT = "/fournisseurs/export";
    private static final String EN_TETE =
            "Nom;Contact;Email;Téléphone;Adresse;Statut";

    @Autowired private MockMvc mvc;
    @Autowired private FournisseurRepository fournisseurs;

    @BeforeEach
    void initialiser() {
        fournisseurs.deleteAll();
        fournisseurs.save(fournisseur("Atlas Fournitures", "Marie", "contact@atlas.ma"));
        fournisseurs.save(fournisseur("Zephyr Distribution", "Paul", "contact@zephyr.ma"));
        Fournisseur ancien = fournisseur("Ancien Fournisseur", "Jean", "contact@ancien.ma");
        ancien.setArchive(true);
        fournisseurs.save(ancien);
    }

    private Fournisseur fournisseur(String nom, String contact, String email) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setContact(contact);
        f.setEmail(email);
        f.setTelephone("+212 600000000");
        f.setAdresse("Casablanca");
        return f;
    }

    @Test
    @DisplayName("Un visiteur anonyme ne peut pas telecharger l'annuaire")
    void anonymeRedirige() throws Exception {
        mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("Le CSV est UTF-8 avec BOM, separateur ';', accents et nom de fichier horodate")
    @WithMockUser(roles = "GESTIONNAIRE")
    void formatDuFichier() throws Exception {
        String disposition = mvc.perform(get(CHEMIN_EXPORT))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(containsString("\uFEFF" + EN_TETE + "\r\n")))
                .andExpect(content().string(containsString(
                        "Atlas Fournitures;Marie;contact@atlas.ma;'+212 600000000;Casablanca;Actif\r\n")))
                .andExpect(content().string(containsString(";Archivé\r\n")))
                .andReturn().getResponse().getHeader("Content-Disposition");

        assertThat(disposition).matches("attachment; filename=\"stockflow_fournisseurs_\\d{8}_\\d{4}\\.csv\"");
    }

    @Test
    @DisplayName("La recherche filtre l'export et le tri respecte le sens demande")
    @WithMockUser(roles = "ADMINISTRATEUR")
    void filtreEtTri() throws Exception {
        String csvFiltre = mvc.perform(get(CHEMIN_EXPORT).param("q", "atlas"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Atlas Fournitures")))
                .andExpect(content().string(not(containsString("Zephyr"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(csvFiltre.lines().count()).isEqualTo(2); // en-tete + une ligne

        String csvTrie = mvc.perform(get(CHEMIN_EXPORT).param("ordre", "desc"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(csvTrie.indexOf("Zephyr Distribution")).isLessThan(csvTrie.indexOf("Atlas Fournitures"));
    }

    @Test
    @DisplayName("Une valeur commencant par '=' ne devient pas une formule Excel")
    @WithMockUser(roles = "GESTIONNAIRE")
    void protectionContreLesFormules() throws Exception {
        fournisseurs.save(fournisseur("=SUM(1)", "Comptable", "formule@exemple.ma"));

        mvc.perform(get(CHEMIN_EXPORT).param("q", "SUM"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("'=SUM(1)")))
                .andExpect(content().string(not(containsString(";=SUM(1)"))));
    }

    @Test
    @DisplayName("L'annuaire propose le bouton d'export avec la recherche et le tri actifs")
    @WithMockUser(roles = "GESTIONNAIRE")
    void boutonDansLAnnuaire() throws Exception {
        mvc.perform(get("/fournisseurs").param("q", "atlas").param("ordre", "desc"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/fournisseurs/export")))
                .andExpect(content().string(containsString("q=atlas")))
                .andExpect(content().string(containsString("ordre=desc")));
    }
}
