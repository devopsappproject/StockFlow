package ma.isga.stockflow;

import ma.isga.stockflow.dto.UtilisateurForm;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.repository.UtilisateurRepository;
import ma.isga.stockflow.service.UtilisateurService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests d'integration web : protection des pages et controle des roles
 * (US-02, US-03, US-05).
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecuriteWebTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UtilisateurService service;
    @Autowired private UtilisateurRepository repository;

    private void creerGestionnaire(String email) {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom("Gestionnaire Test");
        f.setEmail(email);
        f.setRole(Role.GESTIONNAIRE);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        service.creer(f);
        // On neutralise le changement impose pour tester les autorisations.
        service.changerMotDePasse(email, "Provisoire2026", "Gestion2026", "Gestion2026");
    }

    @Test
    @DisplayName("US-03 : une page protegee redirige un visiteur anonyme vers la connexion")
    void pageProtegeeRedirigeVersLogin() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @DisplayName("US-02 : la page de connexion est accessible sans authentification")
    void loginAccessible() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Se connecter")));
    }

    @Test
    @DisplayName("US-02 : des identifiants invalides reaffichent le formulaire avec une erreur generique")
    void identifiantsInvalides() throws Exception {
        mockMvc.perform(post("/login")
                        .param("username", "inconnu@stockflow.ma")
                        .param("password", "FauxMdp2026")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?erreur=invalide&u=inconnu%40stockflow.ma"));
    }

    @Test
    @DisplayName("US-05 : un gestionnaire recoit une erreur 403 sur la gestion des utilisateurs")
    @WithMockUser(username = "gestionnaire@stockflow.ma", roles = "GESTIONNAIRE")
    void gestionnaireInterditSurUtilisateurs() throws Exception {
        creerGestionnaire("gestionnaire@stockflow.ma");

        mockMvc.perform(get("/utilisateurs"))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/acces-refuse"));
    }

    @Test
    @DisplayName("US-05 : un administrateur accede a la gestion des utilisateurs")
    @WithMockUser(username = "admin@stockflow.ma", roles = "ADMINISTRATEUR")
    void administrateurAutoriseSurUtilisateurs() throws Exception {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom("Admin Test");
        f.setEmail("admin@stockflow.ma");
        f.setRole(Role.ADMINISTRATEUR);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        service.creer(f);
        service.changerMotDePasse("admin@stockflow.ma", "Provisoire2026", "Admin2026", "Admin2026");

        mockMvc.perform(get("/utilisateurs"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/liste"));
    }

    @Test
    @DisplayName("US-04 : apres un changement reussi, on revient au login sans message d'expiration")
    @WithMockUser(username = "neuf@stockflow.ma", roles = "GESTIONNAIRE")
    void changementReussiRedirigeVersLoginAvecSucces() throws Exception {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom("Compte Neuf");
        f.setEmail("neuf@stockflow.ma");
        f.setRole(Role.GESTIONNAIRE);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        service.creer(f);

        // Le changement doit deconnecter proprement : surtout pas /login?expiree,
        // qui afficherait un message d'expiration de session trompeur.
        mockMvc.perform(post("/changer-mot-de-passe")
                        .param("motDePasseActuel", "Provisoire2026")
                        .param("nouveauMotDePasse", "Nouveau2026")
                        .param("confirmation", "Nouveau2026")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?motdepasse"));

        mockMvc.perform(get("/login").param("motdepasse", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString("Mot de passe modifie")));
    }

    @Test
    @DisplayName("US-04 : tant que le mot de passe est provisoire, tout renvoie vers le changement")
    @WithMockUser(username = "neuf@stockflow.ma", roles = "GESTIONNAIRE")
    void changementImposeBloqueLaNavigation() throws Exception {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom("Compte Neuf");
        f.setEmail("neuf@stockflow.ma");
        f.setRole(Role.GESTIONNAIRE);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        service.creer(f);

        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/changer-mot-de-passe"));
    }
}
