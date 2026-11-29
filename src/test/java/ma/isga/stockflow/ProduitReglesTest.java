package ma.isga.stockflow;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.AlerteStockService;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.ProduitService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Regles metier du catalogue produits, testees sans contexte Spring ni base :
 * seuil d'alerte, valeur du stock, unicite de la reference et champs
 * obligatoires du formulaire.
 */
@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class ProduitReglesTest {

    private static ValidatorFactory fabrique;
    private static Validator validateur;

    @Mock private ProduitRepository produits;
    @Mock private FournisseurRepository fournisseurs;
    @Mock private ExportCsvService exportCsv;
    @Mock private MouvementStockRepository mouvements;
    @Mock private AlerteStockService alertes;
    @InjectMocks private ProduitService service;

    @BeforeAll
    static void ouvrirValidateur() {
        fabrique = Validation.buildDefaultValidatorFactory();
        validateur = fabrique.getValidator();
    }

    @AfterAll
    static void fermerValidateur() {
        fabrique.close();
    }

    private static Produit produit(int stock, int seuil) {
        return new Produit("REF-UNIT", "Produit", new BigDecimal("12.50"), stock, seuil, null);
    }

    private static ProduitForm formulaire() {
        ProduitForm form = new ProduitForm();
        form.setReference("REF-UNIT");
        form.setNom("Produit");
        form.setPrix(new BigDecimal("12.50"));
        form.setStockActuel(4);
        form.setSeuil(2);
        form.setFournisseurId(1L);
        return form;
    }

    private static Set<String> champsEnErreur(ProduitForm form) {
        return validateur.validate(form).stream()
                .map(v -> v.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    @DisplayName("Le seuil d'alerte est inclusif : alerte des que stock <= seuil")
    void seuilAlerteInclusif() {
        assertThat(produit(11, 10).estSousSeuil()).isFalse();
        assertThat(produit(10, 10).estSousSeuil()).isTrue();
        assertThat(produit(9, 10).estSousSeuil()).isTrue();
        assertThat(produit(0, 10).estSousSeuil()).isTrue();
    }

    @Test
    @DisplayName("La rupture seche correspond a un stock nul ou negatif")
    void ruptureSeche() {
        assertThat(produit(1, 10).estEnRupture()).isFalse();
        assertThat(produit(0, 10).estEnRupture()).isTrue();
    }

    @Test
    @DisplayName("La valeur du stock est le prix unitaire multiplie par la quantite")
    void valeurDuStock() {
        assertThat(produit(4, 2).getValeurStock()).isEqualByComparingTo("50.00");

        Produit sansPrix = produit(4, 2);
        sansPrix.setPrix(null);
        assertThat(sansPrix.getValeurStock()).isEqualByComparingTo("0");

        Produit stockNul = produit(0, 2);
        assertThat(stockNul.getValeurStock()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Une reference deja utilisee est refusee sans ecriture en base")
    void uniciteReference() {
        when(produits.existsByReferenceIgnoreCase("REF-UNIT")).thenReturn(true);

        assertThatThrownBy(() -> service.creer(formulaire()))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("REF-UNIT")
                .hasMessageContaining("existe deja");

        verify(produits, never()).saveAndFlush(any());
        verifyNoInteractions(alertes);
    }

    @Test
    @DisplayName("Une reference libre est acceptee et declenche la verification du seuil")
    void referenceLibreAcceptee() {
        when(produits.existsByReferenceIgnoreCase("REF-UNIT")).thenReturn(false);
        when(fournisseurs.findById(1L)).thenReturn(java.util.Optional.of(new Fournisseur()));
        when(produits.saveAndFlush(any(Produit.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(service.creer(formulaire()).getReference()).isEqualTo("REF-UNIT");
        verify(alertes).verifier(any(Produit.class));
    }

    @Test
    @DisplayName("Tous les champs obligatoires du formulaire sont signales")
    void champsObligatoires() {
        Set<String> erreurs = champsEnErreur(new ProduitForm());

        assertThat(erreurs).contains("reference", "nom", "prix", "stockActuel", "seuil", "fournisseurId");
    }

    @Test
    @DisplayName("Espaces, prix nul et quantites negatives sont refuses")
    void valeursInvalidesRefusees() {
        ProduitForm form = formulaire();
        form.setReference("   ");
        form.setNom("");
        form.setPrix(BigDecimal.ZERO);
        form.setStockActuel(-1);
        form.setSeuil(-2);

        assertThat(champsEnErreur(form))
                .contains("reference", "nom", "prix", "stockActuel", "seuil");
    }

    @Test
    @DisplayName("Un formulaire complet et valide ne produit aucune violation")
    void formulaireValide() {
        assertThat(champsEnErreur(formulaire())).isEmpty();
    }
}
