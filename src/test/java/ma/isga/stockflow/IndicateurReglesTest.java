package ma.isga.stockflow;

import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.TableauDeBord;
import ma.isga.stockflow.service.TableauDeBordService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Regles des indicateurs et des series, isolees de Spring et de la base. */
@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class IndicateurReglesTest {

    private static final ZoneId ZONE = ZoneOffset.UTC;
    private static final Clock HORLOGE = Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZONE);

    @Mock private ProduitRepository produits;
    @Mock private CommandeRepository commandes;
    @Mock private MouvementStockRepository mouvements;
    @Mock private AlerteStockRepository alertes;
    @Mock private ExportCsvService exportCsv;

    private TableauDeBordService service() {
        return new TableauDeBordService(produits, commandes, mouvements, alertes, exportCsv, HORLOGE);
    }

    private MouvementStock sortie(Produit produit, int quantite, LocalDate date) {
        MouvementStock mouvement = mock(MouvementStock.class);
        when(mouvement.getQuantite()).thenReturn(-quantite);
        when(mouvement.getProduit()).thenReturn(produit);
        when(mouvement.getDate()).thenReturn(date.atStartOfDay(ZONE).toInstant());
        return mouvement;
    }

    @Test
    @DisplayName("Les taux de marge sont calcules et arrondis a une decimale")
    void tauxDeMargeEtArrondis() {
        TableauDeBord.ProduitVendu tiers = new TableauDeBord.ProduitVendu(
                null, 3, new BigDecimal("3.00"), new BigDecimal("1.00"));
        TableauDeBord.ProduitVendu deuxTiers = new TableauDeBord.ProduitVendu(
                null, 1, new BigDecimal("3.00"), new BigDecimal("2.00"));
        TableauDeBord.StatistiqueVente negatif = new TableauDeBord.StatistiqueVente(
                "jour", 0, new BigDecimal("-3.00"), new BigDecimal("1.00"));

        assertThat(tiers.tauxDeMarge()).isEqualByComparingTo("33.3");
        assertThat(deuxTiers.tauxDeMarge()).isEqualByComparingTo("66.7");
        assertThat(negatif.tauxDeMarge()).isEqualByComparingTo("-33.3");
        assertThat(TableauDeBord.StatistiqueVente.vide("jour").tauxDeMarge()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Une statistique vide accumule les quantites, le chiffre d'affaires et la marge")
    void accumulationDesStatistiques() {
        TableauDeBord.StatistiqueVente cumul = TableauDeBord.StatistiqueVente.vide("jour")
                .plus(2, new BigDecimal("20.00"), new BigDecimal("8.00"))
                .plus(3, new BigDecimal("30.00"), new BigDecimal("12.00"));

        assertThat(cumul.quantite()).isEqualTo(5);
        assertThat(cumul.chiffreAffaires()).isEqualByComparingTo("50.00");
        assertThat(cumul.marge()).isEqualByComparingTo("20.00");
        assertThat(cumul.tauxDeMarge()).isEqualByComparingTo("40.0");
    }

    @Test
    @DisplayName("Les series journalieres, mensuelles et annuelles aggregent les sorties")
    void seriesJournalieresMensuellesEtAnnuelles() {
        Produit clavier = mock(Produit.class);
        when(clavier.getPrix()).thenReturn(new BigDecimal("10.00"));
        when(clavier.margeUnitaire()).thenReturn(new BigDecimal("4.00"));

        List<MouvementStock> sorties = List.of(
                sortie(clavier, 5, LocalDate.of(2026, 11, 25)),
                sortie(clavier, 3, LocalDate.of(2026, 11, 24)),
                sortie(clavier, 1, LocalDate.of(2026, 10, 15)));
        when(mouvements.sortiesDepuis(any())).thenReturn(sorties);
        when(produits.countByArchiveFalse()).thenReturn(1L);
        when(produits.valeurTotaleDuStock()).thenReturn(new BigDecimal("100.00"));
        when(produits.compterSousSeuil()).thenReturn(0L);
        when(produits.produitsAReapprovisionner(any())).thenReturn(List.of());
        when(commandes.compterEnCours()).thenReturn(2L);
        when(commandes.countByStatut(StatutCommande.EN_ATTENTE)).thenReturn(1L);
        when(commandes.countByStatut(StatutCommande.VALIDEE)).thenReturn(1L);
        when(commandes.recentes(any())).thenReturn(List.of());
        when(mouvements.derniers(any())).thenReturn(List.of());

        TableauDeBord tdb = service().construire();

        assertThat(tdb.margeParJour()).hasSize(TableauDeBordService.NB_JOURS);
        TableauDeBord.StatistiqueVente jour = tdb.margeParJour().get(6);
        assertThat(jour.libelle()).isEqualTo("25/11/2026");
        assertThat(jour.quantite()).isEqualTo(5);
        assertThat(jour.chiffreAffaires()).isEqualByComparingTo("50.00");
        assertThat(jour.marge()).isEqualByComparingTo("20.00");

        assertThat(tdb.margeParMois()).hasSize(TableauDeBordService.NB_MOIS);
        assertThat(tdb.margeParMois())
                .filteredOn(s -> s.libelle().equals("11/2026"))
                .singleElement()
                .satisfies(s -> assertThat(s.quantite()).isEqualTo(8));
        assertThat(tdb.margeParMois())
                .filteredOn(s -> s.libelle().equals("10/2026"))
                .singleElement()
                .satisfies(s -> assertThat(s.quantite()).isEqualTo(1));

        assertThat(tdb.margeParAnnee()).hasSize(TableauDeBordService.NB_ANNEES);
        assertThat(tdb.margeParAnnee().get(2).libelle()).isEqualTo("2026");
        assertThat(tdb.margeParAnnee().get(2).quantite()).isEqualTo(9);
        assertThat(tdb.totalPeriode().quantite()).isEqualTo(9);
    }

    @Test
    @DisplayName("Les hauteurs de barres sont des pourcentages bornes et arrondis")
    void pourcentagesDesBarres() {
        Produit clavier = mock(Produit.class);
        when(clavier.getPrix()).thenReturn(new BigDecimal("10.00"));
        when(clavier.margeUnitaire()).thenReturn(new BigDecimal("4.00"));

        List<MouvementStock> sorties = List.of(sortie(clavier, 5, LocalDate.of(2026, 11, 25)));
        when(mouvements.sortiesDepuis(any())).thenReturn(sorties);
        when(produits.countByArchiveFalse()).thenReturn(1L);
        when(produits.valeurTotaleDuStock()).thenReturn(new BigDecimal("100.00"));
        when(produits.compterSousSeuil()).thenReturn(0L);
        when(produits.produitsAReapprovisionner(any())).thenReturn(List.of());
        when(commandes.compterEnCours()).thenReturn(0L);
        when(commandes.countByStatut(StatutCommande.EN_ATTENTE)).thenReturn(0L);
        when(commandes.countByStatut(StatutCommande.VALIDEE)).thenReturn(0L);
        when(commandes.recentes(any())).thenReturn(List.of());
        when(mouvements.derniers(any())).thenReturn(List.of());

        TableauDeBord tdb = service().construire();

        assertThat(tdb.series()).extracting(TableauDeBord.Serie::cle)
                .containsExactly("jour", "mois", "annee");
        TableauDeBord.Serie jour = tdb.series().get(0);
        assertThat(jour.totalCa()).isEqualByComparingTo("50.00");
        assertThat(jour.totalMarge()).isEqualByComparingTo("20.00");
        TableauDeBord.Barre derniere = jour.barres().get(jour.barres().size() - 1);
        assertThat(derniere.hauteurCa()).isEqualTo(100);
        assertThat(derniere.hauteurMarge()).isEqualTo(40);
        assertThat(jour.barres()).allSatisfy(barre -> {
            assertThat(barre.hauteurCa()).isBetween(0, 100);
            assertThat(barre.hauteurMarge()).isBetween(0, 100);
        });
    }

    @Test
    @DisplayName("Les quatre indicateurs exportes sont formates dans l'ordre attendu")
    void indicateursExportes() {
        when(produits.countByArchiveFalse()).thenReturn(3L);
        when(produits.valeurTotaleDuStock()).thenReturn(new BigDecimal("801.00"));
        when(alertes.countByResolueFalse()).thenReturn(1L);
        when(commandes.compterEnCours()).thenReturn(2L);

        List<TableauDeBord.Indicateur> indicateurs = service().indicateurs();

        assertThat(indicateurs).extracting(TableauDeBord.Indicateur::libelle).containsExactly(
                "Date de generation",
                "Nombre de produits",
                "Valeur totale du stock",
                "Nombre d'alertes actives",
                "Nombre de commandes en cours");
        assertThat(indicateurs).extracting(TableauDeBord.Indicateur::valeur).containsExactly(
                "25/11/2026 10:00", "3", "801,00", "1", "2");
    }
}
