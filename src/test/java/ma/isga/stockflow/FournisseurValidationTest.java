package ma.isga.stockflow;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.service.FournisseurService;
import ma.isga.stockflow.service.MetierException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Regles de validation de l'annuaire des fournisseurs, sans base ni serveur. */
@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class FournisseurValidationTest {

    private static ValidatorFactory fabrique;
    private static Validator validateur;

    @Mock private FournisseurRepository repository;
    @InjectMocks private FournisseurService service;

    @BeforeAll
    static void ouvrirValidateur() {
        fabrique = Validation.buildDefaultValidatorFactory();
        validateur = fabrique.getValidator();
    }

    @AfterAll
    static void fermerValidateur() {
        fabrique.close();
    }

    private static Fournisseur fournisseur(String nom) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setEmail("contact@atlas.ma");
        return f;
    }

    private static Set<String> champsEnErreur(Fournisseur f) {
        return validateur.validate(f).stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("Le nom et l'email sont obligatoires")
    void champsObligatoires() {
        Fournisseur f = new Fournisseur();

        assertThat(champsEnErreur(f)).contains("nom", "email");
    }

    @Test
    @DisplayName("Un email mal forme et un telephone invalide sont refuses")
    void formatsInvalides() {
        Fournisseur f = fournisseur("Atlas");
        f.setEmail("pas-un-email");
        f.setTelephone("abc");

        assertThat(champsEnErreur(f)).contains("email", "telephone");
    }

    @Test
    @DisplayName("Un formulaire complet est valide et les espaces sont normalises")
    void formulaireValideEstNormalise() {
        Fournisseur f = fournisseur("  Atlas Fournitures  ");
        f.setTelephone("+212 600000000");

        assertThat(champsEnErreur(f)).isEmpty();
        assertThat(f.getNom()).isEqualTo("Atlas Fournitures");
    }

    @Test
    @DisplayName("Un nom deja utilise, meme avec une autre casse, est refuse")
    void uniciteDuNom() {
        when(repository.existsByNomIgnoreCase("atlas fournitures")).thenReturn(true);
        Fournisseur doublon = fournisseur("atlas fournitures");

        assertThatThrownBy(() -> service.creer(doublon))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("existe deja");

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Un nom libre est enregistre avec la casse saisie")
    void creationValide() {
        when(repository.existsByNomIgnoreCase("Atlas Fournitures")).thenReturn(false);
        when(repository.saveAndFlush(any(Fournisseur.class))).thenAnswer(i -> i.getArgument(0));
        Fournisseur f = fournisseur("  Atlas Fournitures ");

        assertThat(service.creer(f).getNom()).isEqualTo("Atlas Fournitures");
        verify(repository).saveAndFlush(f);
    }

    @Test
    @DisplayName("Un nom vide est refuse avant toute consultation de la base")
    void nomVideRefuseAvantLaBase() {
        assertThatThrownBy(() -> service.creer(fournisseur("   ")))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("obligatoire");

        verifyNoInteractions(repository);
    }
}
