package ma.isga.stockflow;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regles de verrouillage de compte (US-02), testees sans contexte Spring.
 *
 * <p>{@link Utilisateur} porte ces regles lui-meme : le comptage des echecs,
 * le verrouillage au cinquieme et la remise a zero. Rien ici ne touche la
 * base, l'entite est instanciee directement.</p>
 */
@Tag("unitaire")
class UtilisateurReglesTest {

    private Utilisateur compte() {
        return new Utilisateur("Salma Bennani", "salma@stockflow.ma",
                "$2a$10$hachefictifpourlestests", Role.GESTIONNAIRE);
    }

    // ---------- Comptage des echecs ----------

    @Test
    @DisplayName("US-02 : un compte neuf n'est ni verrouille ni en echec")
    void compteNeuf() {
        Utilisateur u = compte();

        assertThat(u.getTentativesEchouees()).isZero();
        assertThat(u.estVerrouille()).isFalse();
        assertThat(u.getVerrouilleJusqua()).isNull();
    }

    @Test
    @DisplayName("US-02 : quatre echecs ne verrouillent pas encore le compte")
    void quatreEchecsNeVerrouillentPas() {
        Utilisateur u = compte();

        for (int i = 0; i < Utilisateur.MAX_TENTATIVES - 1; i++) {
            u.enregistrerEchecConnexion();
        }

        assertThat(u.getTentativesEchouees()).isEqualTo(4);
        assertThat(u.estVerrouille()).isFalse();
        assertThat(u.getVerrouilleJusqua()).isNull();
    }

    @Test
    @DisplayName("US-02 : le cinquieme echec consecutif verrouille le compte")
    void cinquiemeEchecVerrouille() {
        Utilisateur u = compte();

        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }

        assertThat(u.getTentativesEchouees()).isEqualTo(Utilisateur.MAX_TENTATIVES);
        assertThat(u.estVerrouille()).isTrue();
        assertThat(u.getVerrouilleJusqua()).isNotNull();
    }

    // ---------- Duree du verrouillage ----------

    @Test
    @DisplayName("US-02 : le verrouillage court sur quinze minutes")
    void dureeDeQuinzeMinutes() {
        Utilisateur u = compte();

        LocalDateTime avant = LocalDateTime.now();
        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }
        LocalDateTime apres = LocalDateTime.now();

        // La fin du verrouillage tombe 15 minutes apres l'instant du cinquieme
        // echec, qui s'est produit entre "avant" et "apres".
        assertThat(u.getVerrouilleJusqua())
                .isAfterOrEqualTo(avant.plusMinutes(Utilisateur.DUREE_VERROUILLAGE_MINUTES))
                .isBeforeOrEqualTo(apres.plusMinutes(Utilisateur.DUREE_VERROUILLAGE_MINUTES));
        assertThat(Utilisateur.DUREE_VERROUILLAGE_MINUTES).isEqualTo(15);
    }

    @Test
    @DisplayName("US-02 : le compte se debloque de lui-meme une fois le delai passe")
    void deblocageAutomatiqueApresLeDelai() {
        Utilisateur u = compte();
        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }
        assertThat(u.estVerrouille()).isTrue();

        // On simule l'ecoulement du temps en ramenant l'echeance dans le passe,
        // plutot que d'attendre quinze minutes.
        u.setVerrouilleJusqua(LocalDateTime.now().minusSeconds(1));

        assertThat(u.estVerrouille()).isFalse();
    }

    @Test
    @DisplayName("US-02 : une echeance encore a venir maintient le compte verrouille")
    void verrouilleTantQueLecheanceEstFuture() {
        Utilisateur u = compte();
        u.setVerrouilleJusqua(LocalDateTime.now().plusSeconds(30));

        assertThat(u.estVerrouille()).isTrue();
    }

    @Test
    @DisplayName("US-02 : les echecs au-dela du cinquieme repoussent l'echeance")
    void echecSupplementaireRepousseLecheance() {
        Utilisateur u = compte();
        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }
        LocalDateTime premiereEcheance = u.getVerrouilleJusqua();

        u.setVerrouilleJusqua(premiereEcheance.minusMinutes(5)); // on vieillit l'echeance
        u.enregistrerEchecConnexion();

        assertThat(u.getTentativesEchouees()).isEqualTo(6);
        assertThat(u.getVerrouilleJusqua()).isAfter(premiereEcheance.minusMinutes(5));
    }

    // ---------- Remise a zero ----------

    @Test
    @DisplayName("US-02 : une connexion reussie efface les echecs et le verrouillage")
    void succesRemetLesCompteursAZero() {
        Utilisateur u = compte();
        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }

        u.enregistrerSuccesConnexion();

        assertThat(u.getTentativesEchouees()).isZero();
        assertThat(u.getVerrouilleJusqua()).isNull();
        assertThat(u.estVerrouille()).isFalse();
        assertThat(u.getDerniereConnexion()).isNotNull();
    }

    @Test
    @DisplayName("US-02 : un administrateur peut deverrouiller sans attendre le delai")
    void deverrouillageManuel() {
        Utilisateur u = compte();
        for (int i = 0; i < Utilisateur.MAX_TENTATIVES; i++) {
            u.enregistrerEchecConnexion();
        }

        u.deverrouiller();

        assertThat(u.estVerrouille()).isFalse();
        assertThat(u.getTentativesEchouees()).isZero();
        // Le deverrouillage n'est pas une connexion : la derniere connexion
        // ne doit pas etre horodatee.
        assertThat(u.getDerniereConnexion()).isNull();
    }

    @Test
    @DisplayName("US-02 : le compteur repart de zero apres chaque succes")
    void compteurNonCumulatifEntreDeuxSuccesses() {
        Utilisateur u = compte();

        u.enregistrerEchecConnexion();
        u.enregistrerEchecConnexion();
        u.enregistrerSuccesConnexion();
        u.enregistrerEchecConnexion();
        u.enregistrerEchecConnexion();
        u.enregistrerEchecConnexion();

        // Cinq echecs au total, mais seulement trois consecutifs.
        assertThat(u.getTentativesEchouees()).isEqualTo(3);
        assertThat(u.estVerrouille()).isFalse();
    }

    // ---------- Role et affichage ----------

    @Test
    @DisplayName("US-05 : le role administrateur est reconnu, le gestionnaire ne l'est pas")
    void roleAdministrateur() {
        Utilisateur gestionnaire = compte();
        Utilisateur admin = new Utilisateur("Younes Alami", "younes@stockflow.ma",
                "$2a$10$hachefictifpourlestests", Role.ADMINISTRATEUR);

        assertThat(gestionnaire.estAdministrateur()).isFalse();
        assertThat(admin.estAdministrateur()).isTrue();
    }

    @Test
    @DisplayName("Les initiales de l'avatar tiennent sur un nom simple comme sur un nom compose")
    void initiales() {
        assertThat(compte().getInitiales()).isEqualTo("SB");
        assertThat(new Utilisateur("Anass", "a@b.ma", "x", Role.GESTIONNAIRE)
                .getInitiales()).isEqualTo("A");
        assertThat(new Utilisateur("  marie claire dupont  ", "m@b.ma", "x", Role.GESTIONNAIRE)
                .getInitiales()).isEqualTo("MD");
    }
}
