package ma.isga.stockflow;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Export CSV des alertes de stock (SAD-43 / US-35).
 * Chaque test correspond a un critere d'acceptation du ticket.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExportAlertesWebTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private AlerteStockRepository alertes;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    @BeforeEach
    void jeuDeDonnees() {
        alertes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur f = new Fournisseur();
        f.setNom("Atlas");
        f.setEmail("contact@atlas.ma");
        fournisseurs.saveAndFlush(f);

        Produit vis = produits.saveAndFlush(
                new Produit("REF-001", "Vis à tête plate", new BigDecimal("10.00"), 2, 5, f));
        Produit ecrou = produits.saveAndFlush(
                new Produit("REF-002", "Ecrou", new BigDecimal("5.00"), 0, 3, f));

        // Une alerte active et une alerte deja resolue.
        alertes.saveAndFlush(new AlerteStock(vis, 2, 5, "Stock faible"));
        AlerteStock resolue = new AlerteStock(ecrou, 0, 3, "Rupture");
        resolue.resoudre();
        alertes.saveAndFlush(resolue);
    }

    private String corps(MvcResult r) {
        return new String(r.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    // ---------- Colonnes ----------

    @Test
    @DisplayName("US-35 : l'export contient les sept colonnes attendues")
    @WithMockUser(roles = "GESTIONNAIRE")
    void colonnesAttendues() throws Exception {
        MvcResult r = mockMvc.perform(get("/alertes/export.csv").param("statut", "toutes"))
                .andExpect(status().isOk())
                .andReturn();

        String entete = corps(r).lines().findFirst().orElseThrow();
        assertThat(entete).isEqualTo("﻿Date d'alerte;Reference produit;Nom produit;"
                + "Stock au declenchement;Seuil;Statut;Date de resolution");
    }

    @Test
    @DisplayName("US-35 : chaque alerte expose son produit, son stock au declenchement et son statut")
    @WithMockUser(roles = "GESTIONNAIRE")
    void contenuDesLignes() throws Exception {
        String csv = corps(mockMvc.perform(get("/alertes/export.csv").param("statut", "toutes")).andReturn());

        assertThat(csv).contains("REF-001;Vis à tête plate;2;5;Active;");
        assertThat(csv).contains("REF-002;Ecrou;0;3;Resolue;");
        assertThat(csv.lines().count()).isEqualTo(3); // en-tete + 2 alertes
    }

    @Test
    @DisplayName("US-35 : une alerte active n'a pas de date de resolution")
    @WithMockUser(roles = "GESTIONNAIRE")
    void alerteActiveSansDateDeResolution() throws Exception {
        String csv = corps(mockMvc.perform(get("/alertes/export.csv").param("statut", "actives")).andReturn());

        String ligne = csv.lines().toList().get(1);
        assertThat(ligne).endsWith("Active;");
    }

    // ---------- Filtre par statut ----------

    @Test
    @DisplayName("US-35 : sans parametre, seules les alertes actives sont exportees")
    @WithMockUser(roles = "GESTIONNAIRE")
    void parDefautSeulementLesActives() throws Exception {
        String csv = corps(mockMvc.perform(get("/alertes/export.csv")).andReturn());

        assertThat(csv).contains("Vis à tête plate").doesNotContain("Ecrou");
        assertThat(csv.lines().count()).isEqualTo(2);
    }

    @Test
    @DisplayName("US-35 : le filtre resolues ne renvoie que les alertes resolues")
    @WithMockUser(roles = "GESTIONNAIRE")
    void filtreResolues() throws Exception {
        String csv = corps(mockMvc.perform(get("/alertes/export.csv").param("statut", "resolues")).andReturn());

        assertThat(csv).contains("Ecrou").doesNotContain("Vis à tête plate");
    }

    @Test
    @DisplayName("US-35 : un filtre inconnu retombe sur les alertes actives")
    @WithMockUser(roles = "GESTIONNAIRE")
    void filtreInconnuToleré() throws Exception {
        String csv = corps(mockMvc.perform(get("/alertes/export.csv").param("statut", "n'importe quoi")).andReturn());

        assertThat(csv).contains("Vis à tête plate").doesNotContain("Ecrou");
    }

    // ---------- En-tetes et encodage ----------

    @Test
    @DisplayName("US-35 : la reponse declare un telechargement CSV horodate")
    @WithMockUser(roles = "GESTIONNAIRE")
    void entetesTelechargement() throws Exception {
        mockMvc.perform(get("/alertes/export.csv").param("statut", "actives"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.matchesPattern(
                                "attachment; filename=\"stockflow_alertes_actives_\\d{8}_\\d{4}\\.csv\"")));
    }

    @Test
    @DisplayName("US-35 : le fichier commence par un BOM et conserve les accents")
    @WithMockUser(roles = "GESTIONNAIRE")
    void bomEtAccents() throws Exception {
        byte[] octets = mockMvc.perform(get("/alertes/export.csv").param("statut", "actives"))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
        assertThat(new String(octets, StandardCharsets.UTF_8)).contains("Vis à tête plate");
    }

    // ---------- Acces ----------

    @Test
    @DisplayName("US-35 : un visiteur anonyme est renvoye vers la connexion")
    void anonymeRedirige() throws Exception {
        mockMvc.perform(get("/alertes/export.csv"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("US-35 : la page de consultation affiche les alertes filtrees")
    @WithMockUser(roles = "GESTIONNAIRE")
    void pageDeConsultation() throws Exception {
        mockMvc.perform(get("/alertes").param("statut", "toutes"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .view().name("alertes/liste"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .model().attribute("filtre", "toutes"));
    }
}
