package ma.isga.stockflow;

import ma.isga.stockflow.dto.UtilisateurForm;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.repository.UtilisateurRepository;
import ma.isga.stockflow.service.UtilisateurService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Export CSV des comptes utilisateurs (SAD-44 / US-36).
 * Chaque test correspond a un critere d'acceptation du ticket.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExportUtilisateursWebTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UtilisateurService service;
    @Autowired private UtilisateurRepository repository;

    @BeforeEach
    void jeuDeDonnees() {
        repository.deleteAll();
        creer("Salma Bennani", "salma@stockflow.ma", Role.GESTIONNAIRE);
        creer("Younes Alami", "younes@stockflow.ma", Role.ADMINISTRATEUR);
        service.basculerActivation(creer("Compte Ferme", "ferme@stockflow.ma", Role.GESTIONNAIRE));
    }

    /**
     * Cree un compte actif et neutralise son mot de passe provisoire.
     *
     * Sans ce changement, FiltreChangementMotDePasse redirige toutes les
     * requetes vers /changer-mot-de-passe et les tests ne verraient jamais
     * l'export : c'est le comportement voulu en production, pas ce que l'on
     * cherche a verifier ici.
     */
    private Long creer(String nom, String email, Role role) {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom(nom);
        f.setEmail(email);
        f.setRole(role);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        Long id = service.creer(f).getId();
        service.changerMotDePasse(email, "Provisoire2026", "Definitif2026", "Definitif2026");
        return id;
    }

    /**
     * Execute la requete d'export et attend la fin de l'ecriture.
     *
     * L'export repond avec un StreamingResponseBody : le corps est ecrit de
     * facon asynchrone, apres le retour initial. Sans ce second dispatch,
     * MockMvc lit un corps vide ou partiel selon le timing.
     */
    private MvcResult exporter(MockHttpServletRequestBuilder requete) throws Exception {
        MvcResult initial = mockMvc.perform(requete).andReturn();
        if (initial.getRequest().isAsyncStarted()) {
            return mockMvc.perform(asyncDispatch(initial)).andReturn();
        }
        return initial;
    }

    private String corps(MvcResult resultat) {
        return new String(resultat.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    // ---------- Acces (critere : seul un administrateur, sinon 403) ----------

    @Test
    @DisplayName("US-36 : un gestionnaire ne peut pas exporter les utilisateurs")
    @WithMockUser(username = "salma@stockflow.ma", roles = "GESTIONNAIRE")
    void gestionnaireInterdit() throws Exception {
        mockMvc.perform(get("/utilisateurs/export"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("US-36 : un visiteur anonyme est renvoye vers la connexion")
    void anonymeRedirige() throws Exception {
        mockMvc.perform(get("/utilisateurs/export"))
                .andExpect(status().is3xxRedirection());
    }

    // ---------- Contenu (critere : nom, email, role, statut, date de creation) ----------

    @Test
    @DisplayName("US-36 : l'export contient exactement les cinq colonnes attendues")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void colonnesAttendues() throws Exception {
        MvcResult resultat = exporter(get("/utilisateurs/export"));

        String csv = corps(resultat);
        String entete = csv.lines().findFirst().orElseThrow();

        assertThat(entete).isEqualTo("﻿Nom;Email;Role;Statut;Date de creation");
    }

    @Test
    @DisplayName("US-36 : chaque compte apparait avec son role et son statut")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void contenuDesLignes() throws Exception {
        String csv = corps(exporter(get("/utilisateurs/export")));

        assertThat(csv).contains("Salma Bennani;salma@stockflow.ma;Gestionnaire de stock;Actif;");
        assertThat(csv).contains("Younes Alami;younes@stockflow.ma;Administrateur;Actif;");
        assertThat(csv).contains("Compte Ferme;ferme@stockflow.ma;Gestionnaire de stock;Desactive;");
        assertThat(csv.lines().count()).isEqualTo(4); // en-tete + 3 comptes
    }

    // ---------- Securite (critere : aucune donnee d'authentification exportee) ----------

    @Test
    @DisplayName("US-36 : aucun mot de passe ni donnee d'authentification n'est exporte")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void aucuneDonneeDAuthentification() throws Exception {
        String csv = corps(exporter(get("/utilisateurs/export")));

        // Un hash BCrypt commence toujours par $2a$ / $2b$ / $2y$.
        assertThat(csv).doesNotContain("$2a$").doesNotContain("$2b$").doesNotContain("$2y$");
        assertThat(csv).doesNotContain("Provisoire2026");
        // Ni les compteurs de securite, qui restent internes.
        assertThat(csv.toLowerCase()).doesNotContain("tentative").doesNotContain("verrouill");
        assertThat(csv.toLowerCase()).doesNotContain("mot de passe").doesNotContain("password");
    }

    // ---------- En-tetes HTTP ----------

    @Test
    @DisplayName("US-36 : la reponse declare un telechargement CSV horodate")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void entetesTelechargement() throws Exception {
        // Passe par exporter() comme les autres : sans le second dispatch, le
        // thread d'ecriture du StreamingResponseBody survit au test et modifie
        // la MockHttpServletResponse pendant qu'on la lit, ce qui provoquait
        // une ConcurrentModificationException intermittente.
        MvcResult resultat = exporter(get("/utilisateurs/export"));

        assertThat(resultat.getResponse().getStatus()).isEqualTo(200);
        assertThat(resultat.getResponse().getContentType()).isEqualTo("text/csv; charset=UTF-8");
        assertThat(resultat.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .matches("attachment; filename=\"stockflow_utilisateurs_\\d{8}_\\d{4}\\.csv\"");
    }

    @Test
    @DisplayName("US-36 : le fichier commence par un BOM UTF-8 et conserve les accents")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void bomEtAccents() throws Exception {
        creer("Zoé Léandre", "zoe@stockflow.ma", Role.GESTIONNAIRE);

        MvcResult resultat = exporter(get("/utilisateurs/export"));
        byte[] octets = resultat.getResponse().getContentAsByteArray();

        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
        assertThat(new String(octets, StandardCharsets.UTF_8)).contains("Zoé Léandre");
    }

    // ---------- Filtre ----------

    @Test
    @DisplayName("US-36 : la recherche active est appliquee a l'export")
    @WithMockUser(username = "younes@stockflow.ma", roles = "ADMINISTRATEUR")
    void rechercheAppliquee() throws Exception {
        String csv = corps(exporter(get("/utilisateurs/export").param("recherche", "salma")));

        assertThat(csv).contains("Salma Bennani");
        assertThat(csv).doesNotContain("Younes Alami");
        assertThat(csv.lines().count()).isEqualTo(2); // en-tete + 1 compte
    }
}
