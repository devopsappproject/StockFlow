package ma.isga.stockflow;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.TableauDeBord;
import ma.isga.stockflow.service.TableauDeBordService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tableau de bord (SAD-28) : indicateurs, ruptures, produits vendus,
 * commandes recentes et statistiques de marge.
 */
@Tag("integration")
@SpringBootTest
@Transactional
class TableauDeBordServiceTest {

    @Autowired private TableauDeBordService service;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private CommandeRepository commandes;
    @Autowired private MouvementStockRepository mouvements;

    private Fournisseur fournisseur;

    @BeforeEach
    void nettoyer() {
        mouvements.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();
        Fournisseur f = new Fournisseur();
        f.setNom("Atlas");
        f.setEmail("contact@atlas.ma");
        fournisseur = fournisseurs.saveAndFlush(f);
    }

    private Produit produit(String ref, String nom, String prixVente, String prixAchat,
                            int stock, int seuil) {
        Produit p = new Produit(ref, nom, new BigDecimal(prixVente), stock, seuil, fournisseur);
        p.setPrixAchat(new BigDecimal(prixAchat));
        return produits.saveAndFlush(p);
    }

    private Commande commande(String numero, StatutCommande statut) {
        Commande c = new Commande();
        c.setNumero(numero);
        c.setFournisseur(fournisseur);
        c.setDateCommande(LocalDate.now());
        c.setStatut(statut);
        c.setMontant(new BigDecimal("100.00"));
        return c;
    }

    /** Enregistre une sortie a une date donnee, en forcant le champ date. */
    private void sortie(Produit p, int quantite, LocalDate date) {
        MouvementStock m = new MouvementStock(p, -quantite, "SORTIE", "vente", "gestionnaire");
        forcerDate(m, date.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant());
        mouvements.saveAndFlush(m);
    }

    private void entree(Produit p, int quantite, LocalDate date) {
        MouvementStock m = new MouvementStock(p, quantite, "ENTREE", "reappro", "gestionnaire");
        forcerDate(m, date.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant());
        mouvements.saveAndFlush(m);
    }

    private void forcerDate(MouvementStock m, Instant date) {
        try {
            Field champ = MouvementStock.class.getDeclaredField("date");
            champ.setAccessible(true);
            champ.set(m, date);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- Indicateurs de synthese ----------

    @Test
    @DisplayName("SAD-28 : les indicateurs comptent les produits, le stock et les commandes en cours")
    void indicateursDeSynthese() {
        produit("A1", "Clavier", "100.00", "60.00", 10, 5);
        produit("A2", "Souris", "50.00", "30.00", 2, 5);

        commandes.saveAndFlush(commande("CMD-1", StatutCommande.EN_ATTENTE));
        commandes.saveAndFlush(commande("CMD-2", StatutCommande.LIVREE));

        TableauDeBord tdb = service.construire();

        assertThat(tdb.nombreProduits()).isEqualTo(2);
        // 10 x 100 + 2 x 50 = 1100
        assertThat(tdb.valeurStock()).isEqualByComparingTo("1100.00");
        assertThat(tdb.commandesEnCours()).isEqualTo(1);
        assertThat(tdb.commandesEnAttente()).isEqualTo(1);
        assertThat(tdb.commandesValidees()).isZero();
        assertThat(tdb.produitsSousSeuil()).isEqualTo(1);
    }

    // ---------- Ruptures ----------

    @Test
    @DisplayName("SAD-28 : les ruptures seches remontent avant les produits sous le seuil")
    void rupturesEnTete() {
        produit("A1", "Bien approvisionne", "10.00", "5.00", 100, 5);
        produit("A2", "Sous le seuil", "10.00", "5.00", 3, 5);
        produit("A3", "En rupture", "10.00", "5.00", 0, 5);

        TableauDeBord tdb = service.construire();

        assertThat(tdb.ruptures()).hasSize(2);
        assertThat(tdb.ruptures().get(0).getNom()).isEqualTo("En rupture");
        assertThat(tdb.ruptures().get(0).estEnRupture()).isTrue();
        assertThat(tdb.ruptures().get(1).getNom()).isEqualTo("Sous le seuil");
        assertThat(tdb.nombreRupturesSeches()).isEqualTo(1);
    }

    @Test
    @DisplayName("SAD-28 : un produit archive n'apparait pas dans les ruptures")
    void produitArchiveExclu() {
        Produit archive = produit("A1", "Archive", "10.00", "5.00", 0, 5);
        archive.setArchive(true);
        produits.saveAndFlush(archive);

        TableauDeBord tdb = service.construire();

        assertThat(tdb.ruptures()).isEmpty();
        assertThat(tdb.nombreProduits()).isZero();
    }

    // ---------- Produits les plus vendus ----------

    @Test
    @DisplayName("SAD-28 : le classement trie par quantite vendue et calcule la marge")
    void classementDesVentes() {
        Produit clavier = produit("A1", "Clavier", "100.00", "60.00", 50, 5);
        Produit souris = produit("A2", "Souris", "50.00", "20.00", 50, 5);

        LocalDate hier = LocalDate.now().minusDays(1);
        sortie(clavier, 3, hier);
        sortie(souris, 10, hier);
        entree(clavier, 100, hier); // une entree ne doit pas compter

        TableauDeBord tdb = service.construire();

        assertThat(tdb.populaires()).hasSize(2);

        TableauDeBord.ProduitVendu premier = tdb.populaires().get(0);
        assertThat(premier.produit().getNom()).isEqualTo("Souris");
        assertThat(premier.quantite()).isEqualTo(10);
        assertThat(premier.chiffreAffaires()).isEqualByComparingTo("500.00");
        assertThat(premier.marge()).isEqualByComparingTo("300.00");   // 10 x (50 - 20)

        TableauDeBord.ProduitVendu second = tdb.populaires().get(1);
        assertThat(second.quantite()).isEqualTo(3);
        assertThat(second.marge()).isEqualByComparingTo("120.00");    // 3 x (100 - 60)
    }

    @Test
    @DisplayName("SAD-28 : sans prix d'achat, la marge vaut le chiffre d'affaires")
    void margeSansPrixDAchat() {
        Produit p = produit("A1", "Sans cout", "80.00", "0.00", 10, 1);
        sortie(p, 2, LocalDate.now());

        TableauDeBord tdb = service.construire();

        TableauDeBord.ProduitVendu vendu = tdb.populaires().get(0);
        assertThat(vendu.chiffreAffaires()).isEqualByComparingTo("160.00");
        assertThat(vendu.marge()).isEqualByComparingTo("160.00");
        assertThat(vendu.tauxDeMarge()).isEqualByComparingTo("100.0");
    }

    @Test
    @DisplayName("SAD-28 : une vente a perte produit une marge negative")
    void margeNegative() {
        Produit p = produit("A1", "Vendu a perte", "10.00", "15.00", 10, 1);
        sortie(p, 4, LocalDate.now());

        TableauDeBord tdb = service.construire();

        assertThat(tdb.populaires().get(0).marge()).isEqualByComparingTo("-20.00");
    }

    // ---------- Statistiques par periode ----------

    @Test
    @DisplayName("SAD-28 : les ventes sont agregees par jour, mois et annee")
    void agregationParPeriode() {
        Produit p = produit("A1", "Clavier", "100.00", "60.00", 500, 5);

        sortie(p, 2, LocalDate.now());
        sortie(p, 3, LocalDate.now());
        sortie(p, 1, LocalDate.now().minusDays(2));

        TableauDeBord tdb = service.construire();

        List<TableauDeBord.StatistiqueVente> jours = tdb.margeParJour();
        TableauDeBord.StatistiqueVente aujourdhui = jours.get(jours.size() - 1);
        assertThat(aujourdhui.quantite()).isEqualTo(5);
        assertThat(aujourdhui.chiffreAffaires()).isEqualByComparingTo("500.00");
        assertThat(aujourdhui.marge()).isEqualByComparingTo("200.00");

        // Le mois courant cumule les trois ventes si elles tombent dans le meme mois.
        List<TableauDeBord.StatistiqueVente> mois = tdb.margeParMois();
        assertThat(mois).hasSize(TableauDeBordService.NB_MOIS);

        List<TableauDeBord.StatistiqueVente> annees = tdb.margeParAnnee();
        assertThat(annees).hasSize(TableauDeBordService.NB_ANNEES);
        assertThat(annees.get(annees.size() - 1).quantite()).isEqualTo(6);
        assertThat(tdb.totalPeriode().quantite()).isEqualTo(6);
        assertThat(tdb.aDesVentes()).isTrue();
    }

    @Test
    @DisplayName("SAD-28 : les periodes sans vente sont conservees a zero")
    void periodesVidesConservees() {
        produit("A1", "Jamais vendu", "100.00", "60.00", 50, 5);

        TableauDeBord tdb = service.construire();

        assertThat(tdb.margeParJour()).hasSize(TableauDeBordService.NB_JOURS);
        assertThat(tdb.margeParJour()).allSatisfy(s -> {
            assertThat(s.quantite()).isZero();
            assertThat(s.marge()).isEqualByComparingTo("0");
        });
        assertThat(tdb.aDesVentes()).isFalse();
    }

    // ---------- Commandes et mouvements ----------

    @Test
    @DisplayName("SAD-28 : les commandes et mouvements recents sont limites et tries")
    void recentsLimites() {
        Produit p = produit("A1", "Clavier", "100.00", "60.00", 500, 5);
        for (int i = 1; i <= 7; i++) {
            commandes.saveAndFlush(commande("CMD-" + i, StatutCommande.EN_ATTENTE));
            sortie(p, i, LocalDate.now());
        }

        TableauDeBord tdb = service.construire();

        assertThat(tdb.commandesRecentes()).hasSize(TableauDeBordService.NB_COMMANDES);
        assertThat(tdb.derniersMouvements()).hasSize(TableauDeBordService.NB_MOUVEMENTS);
    }

    // ---------- Graphique ----------

    @Test
    @DisplayName("SAD-28 : le graphique expose trois series avec des hauteurs bornees")
    void seriesDuGraphique() {
        Produit p = produit("A1", "Clavier", "100.00", "60.00", 500, 5);
        sortie(p, 5, LocalDate.now());

        TableauDeBord tdb = service.construire();

        assertThat(tdb.series()).hasSize(3);
        assertThat(tdb.series()).extracting(TableauDeBord.Serie::cle)
                .containsExactly("jour", "mois", "annee");

        TableauDeBord.Serie jour = tdb.series().get(0);
        assertThat(jour.barres()).hasSize(TableauDeBordService.NB_JOURS);
        assertThat(jour.estVide()).isFalse();
        assertThat(jour.totalCa()).isEqualByComparingTo("500.00");
        assertThat(jour.totalMarge()).isEqualByComparingTo("200.00");

        // La plus grande valeur de la serie donne la barre a 100 %.
        TableauDeBord.Barre derniere = jour.barres().get(jour.barres().size() - 1);
        assertThat(derniere.hauteurCa()).isEqualTo(100);
        assertThat(derniere.hauteurMarge()).isEqualTo(40);   // 200 / 500
        assertThat(derniere.margeNegative()).isFalse();

        assertThat(jour.barres()).allSatisfy(b -> {
            assertThat(b.hauteurCa()).isBetween(0, 100);
            assertThat(b.hauteurMarge()).isBetween(0, 100);
        });
    }

    @Test
    @DisplayName("SAD-28 : sans vente, toutes les barres sont a zero")
    void grapheVide() {
        produit("A1", "Jamais vendu", "100.00", "60.00", 50, 5);

        TableauDeBord tdb = service.construire();

        assertThat(tdb.series()).allSatisfy(s -> {
            assertThat(s.estVide()).isTrue();
            assertThat(s.barres()).allSatisfy(b -> assertThat(b.hauteurCa()).isZero());
        });
    }

    @Test
    @DisplayName("SAD-28 : une marge negative est signalee sur la barre")
    void grapheMargeNegative() {
        Produit p = produit("A1", "Vendu a perte", "10.00", "15.00", 10, 1);
        sortie(p, 2, LocalDate.now());

        TableauDeBord tdb = service.construire();

        TableauDeBord.Serie jour = tdb.series().get(0);
        TableauDeBord.Barre derniere = jour.barres().get(jour.barres().size() - 1);
        assertThat(derniere.margeNegative()).isTrue();
        assertThat(derniere.hauteurMarge()).isPositive();   // mesuree en valeur absolue
    }

    @Test
    @DisplayName("SAD-28 : les commandes ouvertes se detaillent en attente et validees")
    void detailDesCommandesOuvertes() {
        commandes.saveAndFlush(commande("CMD-1", StatutCommande.EN_ATTENTE));
        commandes.saveAndFlush(commande("CMD-2", StatutCommande.VALIDEE));
        commandes.saveAndFlush(commande("CMD-3", StatutCommande.VALIDEE));
        commandes.saveAndFlush(commande("CMD-4", StatutCommande.LIVREE));
        commandes.saveAndFlush(commande("CMD-5", StatutCommande.ANNULEE));

        TableauDeBord tdb = service.construire();

        // Ouvertes = ni livrees ni annulees.
        assertThat(tdb.commandesEnCours()).isEqualTo(3);
        assertThat(tdb.commandesEnAttente()).isEqualTo(1);
        assertThat(tdb.commandesValidees()).isEqualTo(2);
        assertThat(tdb.commandesEnAttente() + tdb.commandesValidees())
                .isEqualTo(tdb.commandesEnCours());
    }
}
