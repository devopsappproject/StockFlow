package ma.isga.stockflow;

import java.math.BigDecimal;
import java.util.*;
import ma.isga.stockflow.model.*;
import ma.isga.stockflow.repository.*;
import ma.isga.stockflow.service.AlerteStockService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class AlerteSeuilReglesTest {
    @Mock AlerteStockRepository alertes;
    @Mock ProduitRepository produits;
    @Mock ExportCsvService exportCsv;
    @InjectMocks AlerteStockService service;

    private Produit produit(int stock) {
        var produit = new Produit("SEUIL-UNIT", "Vis", BigDecimal.TEN, stock, 5, null);
        ReflectionTestUtils.setField(produit, "id", 1L);
        return produit;
    }

    @Test void seuilInclusifEtRupture() {
        assertThat(produit(6).estSousSeuil()).isFalse();
        assertThat(produit(5).estSousSeuil()).isTrue();
        assertThat(produit(4).estSousSeuil()).isTrue();
        assertThat(produit(0).estSousSeuil()).isTrue();
    }

    @Test void franchissementCreeUneAlerteAvecInstantane() {
        var produit = produit(5);
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L)).thenReturn(List.of());
        service.verifier(produit);
        verify(alertes).save(argThat(a -> a.getProduit() == produit && a.getStockActuel() == 5
                && a.getSeuil() == 5 && !a.isResolue() && a.getMessage().contains("SEUIL-UNIT")));
    }

    @Test void appelsRepetesActualisentSansDoublon() {
        var produit = produit(4);
        var active = new AlerteStock(produit, 4, 5, "Initiale");
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L)).thenReturn(List.of(active));
        produit.setStockActuel(2);
        service.verifier(produit);
        service.verifier(produit);
        assertThat(active.getStockActuel()).isEqualTo(2);
        assertThat(active.isResolue()).isFalse();
        verify(alertes, never()).save(any());
    }

    @Test void doublonsResolusEnConservantLaPlusRecente() {
        var produit = produit(2);
        var recente = new AlerteStock(produit, 2, 5, "Récente");
        var ancienne = new AlerteStock(produit, 3, 5, "Ancienne");
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L))
                .thenReturn(List.of(recente, ancienne));
        service.verifier(produit);
        assertThat(recente.isResolue()).isFalse();
        assertThat(ancienne.isResolue()).isTrue();
        assertThat(ancienne.getDateResolution()).isNotNull();
        verify(alertes, never()).save(any());
    }

    @Test void reapprovisionnementResoutSansEffacerLhistorique() {
        var produit = produit(6);
        var active = new AlerteStock(produit, 2, 5, "Stock faible");
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L)).thenReturn(List.of(active));
        service.verifier(produit);
        assertThat(active.isResolue()).isTrue();
        assertThat(active.getStockActuel()).isEqualTo(2);
        verify(alertes, never()).save(any());
    }

    @Test void produitArchiveResoutMemeSousLeSeuil() {
        var produit = produit(0);
        produit.setArchive(true);
        var active = new AlerteStock(produit, 0, 5, "Rupture");
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L)).thenReturn(List.of(active));
        service.verifier(produit);
        assertThat(active.isResolue()).isTrue();
        verify(alertes, never()).save(any());
    }

    @Test void auDessusDuSeuilSansAlerteNeCreeRien() {
        when(alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(1L)).thenReturn(List.of());
        service.verifier(produit(6));
        verify(alertes, never()).save(any());
    }

    @Test void produitNonPersisteIgnore() {
        service.verifier(null);
        service.verifier(new Produit("NEW", "Vis", BigDecimal.TEN, 0, 5, null));
        verifyNoInteractions(alertes);
    }
}
