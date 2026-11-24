package ma.isga.stockflow;

import java.math.BigDecimal;
import java.util.Optional;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class MouvementStockReglesTest {
    @Mock ProduitRepository produits;
    @Mock MouvementStockRepository mouvements;
    @Mock AlerteStockService alertes;
    @InjectMocks MouvementStockService service;

    private Produit produit(int stock) {
        var produit = new Produit("STOCK-UNIT", "Article", BigDecimal.TEN, stock, 5, null);
        when(produits.verrouiller(1L)).thenReturn(Optional.of(produit));
        return produit;
    }

    @Test void entreeConserveLesMetadonnees() {
        var produit = produit(10);
        service.enregistrer(1L, 3, "  Réception été  ", "anass");
        assertThat(produit.getStockActuel()).isEqualTo(13);
        var mouvement = ArgumentCaptor.forClass(MouvementStock.class);
        verify(mouvements).save(mouvement.capture());
        assertThat(mouvement.getValue()).satisfies(m -> {
            assertThat(m.getProduit()).isSameAs(produit);
            assertThat(m.getQuantite()).isEqualTo(3);
            assertThat(m.getType()).isEqualTo("ENTREE");
            assertThat(m.getMotif()).isEqualTo("Réception été");
            assertThat(m.getUtilisateur()).isEqualTo("anass");
            assertThat(m.getDate()).isNotNull();
        });
        verify(alertes).verifier(produit);
    }

    @Test void sortiePeutViderLeStock() {
        var produit = produit(10);
        service.sortir(1L, 10, "Vente", "anass");
        assertThat(produit.getStockActuel()).isZero();
        verify(mouvements).save(argThat(m -> m.getQuantite() == -10 && m.getType().equals("SORTIE")));
        verify(alertes).verifier(produit);
    }

    @Test void stockInsuffisantSansMutation() {
        var produit = produit(4);
        assertThatThrownBy(() -> service.sortir(1L, 5, "Vente", "anass"))
                .isInstanceOf(MetierException.class).hasMessageContaining("insuffisant");
        assertThat(produit.getStockActuel()).isEqualTo(4);
        verifyNoInteractions(mouvements, alertes);
    }

    @Test void quantitesNonPositivesRefuseesAvantLecture() {
        for (int quantite : new int[]{0, -1}) {
            assertThatThrownBy(() -> service.enregistrer(1L, quantite, "Livraison", "anass"))
                    .isInstanceOf(MetierException.class);
            assertThatThrownBy(() -> service.sortir(1L, quantite, "Vente", "anass"))
                    .isInstanceOf(MetierException.class);
        }
        verifyNoInteractions(produits, mouvements, alertes);
    }

    @Test void motifObligatoirePourLesDeuxOperations() {
        for (String motif : new String[]{null, "", "  "}) {
            assertThatThrownBy(() -> service.enregistrer(1L, 1, motif, "anass"))
                    .isInstanceOf(MetierException.class).hasMessageContaining("obligatoire");
            assertThatThrownBy(() -> service.sortir(1L, 1, motif, "anass"))
                    .isInstanceOf(MetierException.class).hasMessageContaining("obligatoire");
        }
        verifyNoInteractions(produits, mouvements, alertes);
    }

    @Test void motifTropLongRefuse() {
        assertThatThrownBy(() -> service.enregistrer(1L, 1, "a".repeat(501), "anass"))
                .isInstanceOf(MetierException.class);
        verifyNoInteractions(produits, mouvements, alertes);
    }

    @Test void debordementRefuseSansMutation() {
        var produit = produit(Integer.MAX_VALUE);
        assertThatThrownBy(() -> service.enregistrer(1L, 1, "Livraison", "anass"))
                .isInstanceOf(MetierException.class);
        assertThat(produit.getStockActuel()).isEqualTo(Integer.MAX_VALUE);
        verifyNoInteractions(mouvements, alertes);
    }

    @Test void produitArchiveRefuse() {
        var produit = produit(10);
        produit.setArchive(true);
        assertThatThrownBy(() -> service.sortir(1L, 1, "Vente", "anass"))
                .isInstanceOf(MetierException.class).hasMessageContaining("archivé");
        assertThat(produit.getStockActuel()).isEqualTo(10);
        verifyNoInteractions(mouvements, alertes);
    }

    @Test void produitInexistantRefuse() {
        when(produits.verrouiller(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enregistrer(1L, 1, "Livraison", "anass"))
                .isInstanceOf(MetierException.class).hasMessageContaining("introuvable");
        verifyNoInteractions(mouvements, alertes);
    }
}
