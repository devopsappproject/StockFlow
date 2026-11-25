package ma.isga.stockflow;

import ma.isga.stockflow.dto.UtilisateurForm;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.UtilisateurRepository;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.UtilisateurService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests des regles metier d'authentification (US-01, US-02, US-04).
 */
@Tag("integration")
@SpringBootTest
@Transactional
class UtilisateurServiceTest {

    @Autowired private UtilisateurService service;
    @Autowired private UtilisateurRepository repository;
    @Autowired private PasswordEncoder encoder;

    private UtilisateurForm formulaire(String email) {
        UtilisateurForm f = new UtilisateurForm();
        f.setNom("Salma Bennani");
        f.setEmail(email);
        f.setRole(Role.GESTIONNAIRE);
        f.setActif(true);
        f.setMotDePasse("Provisoire2026");
        return f;
    }

    @BeforeEach
    void nettoyer() {
        repository.deleteAll();
    }

    // ---------- US-01 ----------

    @Test
    @DisplayName("US-01 : un compte cree est hache et exige un changement de mot de passe")
    void creationCompte() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        assertThat(u.getId()).isNotNull();
        assertThat(u.getMotDePasse()).isNotEqualTo("Provisoire2026");
        assertThat(encoder.matches("Provisoire2026", u.getMotDePasse())).isTrue();
        assertThat(u.isDoitChangerMotDePasse()).isTrue();
        assertThat(u.getRole()).isEqualTo(Role.GESTIONNAIRE);
    }

    @Test
    @DisplayName("US-01 : l'email est unique, quelle que soit la casse")
    void emailUnique() {
        service.creer(formulaire("salma@stockflow.ma"));

        assertThatThrownBy(() -> service.creer(formulaire("SALMA@stockflow.ma")))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("deja utilise");
    }

    @Test
    @DisplayName("US-01 : un compte peut etre desactive puis reactive")
    void activationBascule() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));
        assertThat(u.isActif()).isTrue();

        assertThat(service.basculerActivation(u.getId()).isActif()).isFalse();
        assertThat(service.basculerActivation(u.getId()).isActif()).isTrue();
    }

    @Test
    @DisplayName("US-01 : un mot de passe trop faible est refuse a la creation")
    void motDePasseFaibleRefuse() {
        UtilisateurForm f = formulaire("salma@stockflow.ma");
        f.setMotDePasse("abc");

        assertThatThrownBy(() -> service.creer(f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("8 caracteres");
    }

    // ---------- US-02 ----------

    @Test
    @DisplayName("US-02 : le compte est verrouille apres 5 echecs consecutifs")
    void verrouillageApresCinqEchecs() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        for (int i = 0; i < 4; i++) {
            service.enregistrerEchec(u.getEmail());
        }
        assertThat(service.estVerrouille(u.getEmail())).isFalse();

        service.enregistrerEchec(u.getEmail());
        assertThat(service.estVerrouille(u.getEmail())).isTrue();
    }

    @Test
    @DisplayName("US-02 : une connexion reussie remet les compteurs a zero")
    void succesRemetCompteursAZero() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        service.enregistrerEchec(u.getEmail());
        service.enregistrerEchec(u.getEmail());
        service.enregistrerSucces(u.getEmail());

        Utilisateur recharge = service.parId(u.getId());
        assertThat(recharge.getTentativesEchouees()).isZero();
        assertThat(recharge.getDerniereConnexion()).isNotNull();
    }

    // ---------- US-04 ----------

    @Test
    @DisplayName("US-04 : la reinitialisation par un administrateur impose un changement")
    void reinitialisationImposeChangement() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));
        service.changerMotDePasse(u.getEmail(), "Provisoire2026", "Nouveau2026", "Nouveau2026");
        assertThat(service.parId(u.getId()).isDoitChangerMotDePasse()).isFalse();

        service.reinitialiserMotDePasse(u.getId(), "Reinit2026");

        Utilisateur recharge = service.parId(u.getId());
        assertThat(recharge.isDoitChangerMotDePasse()).isTrue();
        assertThat(encoder.matches("Reinit2026", recharge.getMotDePasse())).isTrue();
    }

    @Test
    @DisplayName("US-04 : le changement echoue si le mot de passe actuel est faux")
    void changementRefuseSiActuelFaux() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        assertThatThrownBy(() ->
                service.changerMotDePasse(u.getEmail(), "MauvaisMdp1", "Nouveau2026", "Nouveau2026"))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("actuel est incorrect");
    }

    @Test
    @DisplayName("US-04 : le changement echoue si la confirmation ne correspond pas")
    void changementRefuseSiConfirmationDifferente() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        assertThatThrownBy(() ->
                service.changerMotDePasse(u.getEmail(), "Provisoire2026", "Nouveau2026", "Autre2026"))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("different");
    }

    @Test
    @DisplayName("US-04 : le nouveau mot de passe doit differer de l'ancien")
    void changementRefuseSiIdentique() {
        Utilisateur u = service.creer(formulaire("salma@stockflow.ma"));

        assertThatThrownBy(() ->
                service.changerMotDePasse(u.getEmail(), "Provisoire2026", "Provisoire2026", "Provisoire2026"))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("different de l'ancien");
    }
}
