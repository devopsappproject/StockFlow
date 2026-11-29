package ma.isga.stockflow;

import ma.isga.stockflow.service.PolitiqueMotDePasse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regles de mot de passe (US-02, US-04), testees sans contexte Spring.
 *
 * <p>{@link PolitiqueMotDePasse} n'a aucune dependance : elle s'instancie
 * directement. Ces tests tournent donc en quelques millisecondes, ce qui est
 * tout l'interet du groupe {@code unitaire} du pipeline.</p>
 */
@Tag("unitaire")
class PolitiqueMotDePasseTest {

    private final PolitiqueMotDePasse politique = new PolitiqueMotDePasse();

    // ---------- Mot de passe conforme ----------

    @ParameterizedTest(name = "\"{0}\" est accepte")
    @ValueSource(strings = {
            "Gestion2026",
            "Abcdefg1",          // exactement la longueur minimale
            "Tr3sLongMotDePasseAvecBeaucoupDeCaracteres",
            "Passe Mot 1",       // les espaces sont autorises
            "Éléonore1x",        // accents : la majuscule accentuee compte
            "aB3$%^&*"           // caracteres speciaux autorises, non exiges
    })
    @DisplayName("US-02 : un mot de passe qui respecte les quatre regles est accepte")
    void motDePasseConforme(String motDePasse) {
        assertThat(politique.estConforme(motDePasse)).isTrue();
        assertThat(politique.valider(motDePasse)).isEmpty();
    }

    // ---------- Les quatre regles, une par une ----------

    @Test
    @DisplayName("US-02 : un mot de passe de moins de huit caracteres est refuse")
    void longueurInsuffisante() {
        List<String> erreurs = politique.valider("Abc1def");  // 7 caracteres

        assertThat(erreurs).hasSize(1);
        assertThat(erreurs.get(0)).contains("8 caracteres");
    }

    @Test
    @DisplayName("US-02 : un mot de passe sans majuscule est refuse")
    void majusculeManquante() {
        assertThat(politique.valider("gestion2026")).containsExactly(
                "Le mot de passe doit contenir au moins une majuscule.");
    }

    @Test
    @DisplayName("US-02 : un mot de passe sans minuscule est refuse")
    void minusculeManquante() {
        assertThat(politique.valider("GESTION2026")).containsExactly(
                "Le mot de passe doit contenir au moins une minuscule.");
    }

    @Test
    @DisplayName("US-02 : un mot de passe sans chiffre est refuse")
    void chiffreManquant() {
        assertThat(politique.valider("GestionAnnee")).containsExactly(
                "Le mot de passe doit contenir au moins un chiffre.");
    }

    // ---------- Cumul et cas limites ----------

    @Test
    @DisplayName("US-02 : toutes les violations sont signalees d'un coup")
    void violationsCumulees() {
        // "abc" : trop court, sans majuscule, sans chiffre. La minuscule est la.
        List<String> erreurs = politique.valider("abc");

        assertThat(erreurs).hasSize(3);
        assertThat(erreurs).anyMatch(e -> e.contains("8 caracteres"))
                .anyMatch(e -> e.contains("majuscule"))
                .anyMatch(e -> e.contains("chiffre"));
    }

    @ParameterizedTest(name = "une valeur vide ou absente donne une seule erreur")
    @ValueSource(strings = {"", " ", "   ", "\t"})
    @DisplayName("US-02 : un mot de passe vide est signale comme obligatoire, sans cumul")
    void motDePasseVide(String motDePasse) {
        // Inutile de reprocher l'absence de majuscule a un champ laisse vide :
        // le message doit rester lisible pour l'utilisateur.
        assertThat(politique.valider(motDePasse))
                .containsExactly("Le mot de passe est obligatoire.");
    }

    @Test
    @DisplayName("US-02 : un mot de passe absent est refuse sans lever d'exception")
    void motDePasseNull() {
        assertThat(politique.valider(null))
                .containsExactly("Le mot de passe est obligatoire.");
        assertThat(politique.estConforme(null)).isFalse();
    }

    @Test
    @DisplayName("US-02 : la longueur minimale annoncee a l'utilisateur est celle qui est appliquee")
    void descriptionCoherenteAvecLaRegle() {
        // La page de connexion affiche DESCRIPTION : si la constante changeait
        // sans le texte, l'utilisateur lirait une regle fausse.
        assertThat(PolitiqueMotDePasse.DESCRIPTION)
                .contains(String.valueOf(PolitiqueMotDePasse.LONGUEUR_MIN));

        String aLaLimite = "Abcdefg1";
        assertThat(aLaLimite).hasSize(PolitiqueMotDePasse.LONGUEUR_MIN);
        assertThat(politique.estConforme(aLaLimite)).isTrue();
        assertThat(politique.estConforme(aLaLimite.substring(1))).isFalse();
    }
}
