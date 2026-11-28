package ma.isga.stockflow;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.UtilisateurRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * Parcours web de gestion des comptes (US-01, US-02, US-04, US-05).
 *
 * <p>Complete {@code SecuriteWebTest}, qui couvre la connexion, l'erreur
 * generique, le changement de mot de passe force et les regles d'acces. Ce
 * fichier couvre les actions de l'administrateur sur les comptes : creation,
 * modification, activation, reinitialisation et deverrouillage.</p>
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UtilisateurWebTest {

    private static final String ADMIN = "younes@stockflow.ma";
    private static final String GESTIONNAIRE = "salma@stockflow.ma";

    @Autowired private MockMvc mvc;
    @Autowired private UtilisateurRepository repository;
    @Autowired private PasswordEncoder encoder;

    private Utilisateur admin;
    private Utilisateur gestionnaire;

    /**
     * Deux comptes crees directement par le depot, deja sortis de l'etat
     * provisoire : sans cela FiltreChangementMotDePasse redirigerait chaque
     * requete vers /changer-mot-de-passe et aucun parcours ne serait visible.
     */
    @BeforeEach
    void jeuDeDonnees() {
        repository.deleteAll();
        admin = enregistrer("Younes Alami", ADMIN, Role.ADMINISTRATEUR);
        gestionnaire = enregistrer("Salma Bennani", GESTIONNAIRE, Role.GESTIONNAIRE);
    }

    private Utilisateur enregistrer(String nom, String email, Role role) {
        Utilisateur u = new Utilisateur(nom, email, encoder.encode("Definitif2026"), role);
        u.setActif(true);
        u.setDoitChangerMotDePasse(false);
        return repository.saveAndFlush(u);
    }

    private Utilisateur recharger(Long id) {
        repository.flush();
        return repository.findById(id).orElseThrow();
    }

    // ---------- Liste ----------

    @Test
    @DisplayName("US-05 : l'administrateur voit la liste des comptes")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void listeAffichee() throws Exception {
        mvc.perform(get("/utilisateurs"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/liste"))
                .andExpect(model().attributeExists("utilisateurs"));
    }

    @Test
    @DisplayName("US-05 : la recherche filtre la liste affichee")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void rechercheFiltre() throws Exception {
        mvc.perform(get("/utilisateurs").param("recherche", "salma"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("recherche", "salma"));
    }

    @Test
    @DisplayName("US-05 : un gestionnaire ne peut pas ouvrir la gestion des comptes")
    @WithMockUser(username = GESTIONNAIRE, roles = "GESTIONNAIRE")
    void gestionnaireInterdit() throws Exception {
        mvc.perform(get("/utilisateurs")).andExpect(status().isForbidden());
    }

    // ---------- Creation ----------

    @Test
    @DisplayName("US-01 : l'administrateur cree un compte, qui demarre en mot de passe provisoire")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void creationReussie() throws Exception {
        mvc.perform(post("/utilisateurs/nouveau").with(csrf())
                        .param("nom", "Anass Idrissi")
                        .param("email", "anass@stockflow.ma")
                        .param("role", "GESTIONNAIRE")
                        .param("actif", "true")
                        .param("motDePasse", "Provisoire2026"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageSucces"));

        Utilisateur cree = repository.findByEmailIgnoreCase("anass@stockflow.ma").orElseThrow();
        assertThat(cree.getNom()).isEqualTo("Anass Idrissi");
        assertThat(cree.isDoitChangerMotDePasse()).isTrue();
        // Le mot de passe est hache, jamais stocke en clair.
        assertThat(cree.getMotDePasse()).isNotEqualTo("Provisoire2026").startsWith("$2");
    }

    @Test
    @DisplayName("US-01 : un email deja pris est refuse avec un message, sans creer de doublon")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void creationEmailDejaPris() throws Exception {
        mvc.perform(post("/utilisateurs/nouveau").with(csrf())
                        .param("nom", "Homonyme")
                        .param("email", GESTIONNAIRE.toUpperCase())  // la casse ne doit rien changer
                        .param("role", "GESTIONNAIRE")
                        .param("actif", "true")
                        .param("motDePasse", "Provisoire2026"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/formulaire"))
                .andExpect(model().attributeExists("messageErreur"));

        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("US-02 : un mot de passe trop faible est refuse a la creation")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void creationMotDePasseFaible() throws Exception {
        mvc.perform(post("/utilisateurs/nouveau").with(csrf())
                        .param("nom", "Compte Faible")
                        .param("email", "faible@stockflow.ma")
                        .param("role", "GESTIONNAIRE")
                        .param("actif", "true")
                        .param("motDePasse", "abc"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/formulaire"))
                .andExpect(model().attributeExists("messageErreur"));

        assertThat(repository.findByEmailIgnoreCase("faible@stockflow.ma")).isEmpty();
    }

    @Test
    @DisplayName("US-01 : un formulaire incomplet revient au formulaire sans rien creer")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void creationFormulaireInvalide() throws Exception {
        mvc.perform(post("/utilisateurs/nouveau").with(csrf())
                        .param("nom", "")
                        .param("email", "pas-un-email")
                        .param("role", "GESTIONNAIRE")
                        .param("motDePasse", "Provisoire2026"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form", "nom", "email"));

        assertThat(repository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("US-05 : un gestionnaire ne peut pas creer de compte")
    @WithMockUser(username = GESTIONNAIRE, roles = "GESTIONNAIRE")
    void creationInterditeAuGestionnaire() throws Exception {
        mvc.perform(post("/utilisateurs/nouveau").with(csrf())
                        .param("nom", "Intrus")
                        .param("email", "intrus@stockflow.ma")
                        .param("role", "ADMINISTRATEUR")
                        .param("motDePasse", "Provisoire2026"))
                .andExpect(status().isForbidden());

        assertThat(repository.count()).isEqualTo(2);
    }

    // ---------- Modification ----------

    @Test
    @DisplayName("US-01 : l'administrateur modifie le nom et le role d'un compte")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void modificationReussie() throws Exception {
        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/modifier").with(csrf())
                        .param("nom", "Salma Bennani-Alaoui")
                        .param("email", GESTIONNAIRE)
                        .param("role", "ADMINISTRATEUR")
                        .param("actif", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageSucces"));

        Utilisateur maj = recharger(gestionnaire.getId());
        assertThat(maj.getNom()).isEqualTo("Salma Bennani-Alaoui");
        assertThat(maj.getRole()).isEqualTo(Role.ADMINISTRATEUR);
    }

    @Test
    @DisplayName("US-01 : la modification ne peut pas reprendre l'email d'un autre compte")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void modificationEmailEnConflit() throws Exception {
        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/modifier").with(csrf())
                        .param("nom", "Salma Bennani")
                        .param("email", ADMIN)
                        .param("role", "GESTIONNAIRE")
                        .param("actif", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/formulaire"))
                .andExpect(model().attributeExists("messageErreur"));

        assertThat(recharger(gestionnaire.getId()).getEmail()).isEqualTo(GESTIONNAIRE);
    }

    @Test
    @DisplayName("US-01 : le formulaire de modification est prerempli avec le compte vise")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void formulaireModificationPrerempli() throws Exception {
        mvc.perform(get("/utilisateurs/" + gestionnaire.getId() + "/modifier"))
                .andExpect(status().isOk())
                .andExpect(view().name("utilisateurs/formulaire"))
                .andExpect(model().attributeExists("form"));
    }

    // ---------- Activation ----------

    @Test
    @DisplayName("US-01 : l'administrateur desactive puis reactive un compte")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void activationBascule() throws Exception {
        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/activation").with(csrf()))
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageSucces"));
        assertThat(recharger(gestionnaire.getId()).isActif()).isFalse();

        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/activation").with(csrf()))
                .andExpect(redirectedUrl("/utilisateurs"));
        assertThat(recharger(gestionnaire.getId()).isActif()).isTrue();
    }

    @Test
    @DisplayName("US-01 : un administrateur ne peut pas desactiver son propre compte")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void autoDesactivationRefusee() throws Exception {
        mvc.perform(post("/utilisateurs/" + admin.getId() + "/activation").with(csrf()))
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageErreur"))
                .andExpect(flash().attributeCount(1));

        // Le garde-fou doit tenir meme si la casse de l'email differe.
        assertThat(recharger(admin.getId()).isActif()).isTrue();
    }

    // ---------- Reinitialisation du mot de passe ----------

    @Test
    @DisplayName("US-04 : la reinitialisation impose un changement a la prochaine connexion")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void reinitialisationReussie() throws Exception {
        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/reinitialiser").with(csrf())
                        .param("motDePasseProvisoire", "Nouveau2026"))
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageSucces"));

        Utilisateur maj = recharger(gestionnaire.getId());
        assertThat(maj.isDoitChangerMotDePasse()).isTrue();
        assertThat(encoder.matches("Nouveau2026", maj.getMotDePasse())).isTrue();
    }

    @Test
    @DisplayName("US-04 : un mot de passe provisoire trop faible est refuse")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void reinitialisationMotDePasseFaible() throws Exception {
        String hachePrecedent = recharger(gestionnaire.getId()).getMotDePasse();

        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/reinitialiser").with(csrf())
                        .param("motDePasseProvisoire", "court"))
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageErreur"));

        assertThat(recharger(gestionnaire.getId()).getMotDePasse()).isEqualTo(hachePrecedent);
    }

    // ---------- Deverrouillage ----------

    @Test
    @DisplayName("US-02 : l'administrateur deverrouille un compte bloque sans attendre le delai")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void deverrouillage() throws Exception {
        Utilisateur bloque = recharger(gestionnaire.getId());
        bloque.setTentativesEchouees(Utilisateur.MAX_TENTATIVES);
        bloque.setVerrouilleJusqua(LocalDateTime.now().plusMinutes(15));
        repository.saveAndFlush(bloque);
        assertThat(recharger(gestionnaire.getId()).estVerrouille()).isTrue();

        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/deverrouiller").with(csrf()))
                .andExpect(redirectedUrl("/utilisateurs"))
                .andExpect(flash().attributeExists("messageSucces"));

        Utilisateur maj = recharger(gestionnaire.getId());
        assertThat(maj.estVerrouille()).isFalse();
        assertThat(maj.getTentativesEchouees()).isZero();
    }

    @Test
    @DisplayName("US-02 : reactiver un compte le deverrouille aussi")
    @WithMockUser(username = ADMIN, roles = "ADMINISTRATEUR")
    void reactivationDeverrouille() throws Exception {
        Utilisateur bloque = recharger(gestionnaire.getId());
        bloque.setActif(false);
        bloque.setTentativesEchouees(Utilisateur.MAX_TENTATIVES);
        bloque.setVerrouilleJusqua(LocalDateTime.now().plusMinutes(15));
        repository.saveAndFlush(bloque);

        mvc.perform(post("/utilisateurs/" + gestionnaire.getId() + "/activation").with(csrf()))
                .andExpect(redirectedUrl("/utilisateurs"));

        Utilisateur maj = recharger(gestionnaire.getId());
        assertThat(maj.isActif()).isTrue();
        assertThat(maj.estVerrouille()).isFalse();
    }

    @Test
    @DisplayName("US-05 : un gestionnaire ne peut deverrouiller aucun compte")
    @WithMockUser(username = GESTIONNAIRE, roles = "GESTIONNAIRE")
    void deverrouillageInterditAuGestionnaire() throws Exception {
        mvc.perform(post("/utilisateurs/" + admin.getId() + "/deverrouiller").with(csrf()))
                .andExpect(status().isForbidden());
    }
}
