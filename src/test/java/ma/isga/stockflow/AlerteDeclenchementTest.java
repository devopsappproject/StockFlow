package ma.isga.stockflow;

import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.AlerteStockService;
import ma.isga.stockflow.service.ProduitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Declenchement des alertes de stock (SAD-48).
 *
 * <p>Complete US-24, dont le critere d'acceptation ne couvrait que le
 * mouvement de stock : un produit peut aussi passer sous son seuil a la
 * creation, a la modification du seuil, ou exister en base avant que le
 * module d'alertes ne soit en service.</p>
 */
@Tag("integration")
@SpringBootTest
@Transactional
class AlerteDeclenchementTest {

    @Autowired private ProduitService produitService;
    @Autowired private AlerteStockService alerteService;
    @Autowired private AlerteStockRepository alertes;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    private Fournisseur fournisseur;

    @BeforeEach
    void nettoyer() {
        alertes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur f = new Fournisseur();
        f.setNom("Atlas");
        f.setEmail("contact@atlas.ma");
        fournisseur = fournisseurs.saveAndFlush(f);
    }

    private ProduitForm formulaire(String reference, String nom, int stock, int seuil) {
        ProduitForm form = new ProduitForm();
        form.setReference(reference);
        form.setNom(nom);
        form.setPrix(new BigDecimal("100.00"));
        form.setPrixAchat(new BigDecimal("60.00"));
        form.setStockActuel(stock);
        form.setSeuil(seuil);
        form.setFournisseurId(fournisseur.getId());
        return form;
    }

    /** Insere un produit sans passer par le service : aucune alerte n'est levee. */
    private Produit enBase(String reference, String nom, int stock, int seuil) {
        return produits.saveAndFlush(
                new Produit(reference, nom, new BigDecimal("100.00"), stock, seuil, fournisseur));
    }

    private List<AlerteStock> actives(Long produitId) {
        return alerteService.alertesNonResolues(produitId);
    }

    // ---------- Creation ----------

    @Test
    @DisplayName("SAD-48 : creer un produit deja sous son seuil leve une alerte")
    void creationSousSeuil() {
        Produit produit = produitService.creer(formulaire("REF-001", "Vis", 2, 5));

        assertThat(actives(produit.getId())).hasSize(1);
        assertThat(actives(produit.getId()).get(0).getStockActuel()).isEqualTo(2);
        assertThat(actives(produit.getId()).get(0).getSeuil()).isEqualTo(5);
    }

    @Test
    @DisplayName("SAD-48 : creer un produit en rupture seche leve une alerte")
    void creationEnRupture() {
        Produit produit = produitService.creer(formulaire("REF-002", "Ecrou", 0, 3));

        assertThat(actives(produit.getId())).hasSize(1);
    }

    @Test
    @DisplayName("SAD-48 : creer un produit bien approvisionne ne leve aucune alerte")
    void creationAuDessusDuSeuil() {
        Produit produit = produitService.creer(formulaire("REF-003", "Boulon", 50, 5));

        assertThat(actives(produit.getId())).isEmpty();
    }

    // ---------- Modification du seuil ----------

    @Test
    @DisplayName("SAD-48 : monter le seuil au-dessus du stock leve une alerte")
    void seuilMonteAuDessusDuStock() {
        Produit produit = produitService.creer(formulaire("REF-004", "Rondelle", 8, 5));
        assertThat(actives(produit.getId())).isEmpty();

        ProduitForm form = formulaire("REF-004", "Rondelle", 8, 20);
        produitService.modifier(produit.getId(), form);

        assertThat(actives(produit.getId())).hasSize(1);
        assertThat(actives(produit.getId()).get(0).getSeuil()).isEqualTo(20);
    }

    @Test
    @DisplayName("SAD-48 : descendre le seuil sous le stock resout l'alerte")
    void seuilDescendSousLeStock() {
        Produit produit = produitService.creer(formulaire("REF-005", "Cheville", 8, 20));
        assertThat(actives(produit.getId())).hasSize(1);

        produitService.modifier(produit.getId(), formulaire("REF-005", "Cheville", 8, 2));

        assertThat(actives(produit.getId())).isEmpty();
        assertThat(alertes.findAll()).hasSize(1); // l'historique est conserve
        assertThat(alertes.findAll().get(0).getDateResolution()).isNotNull();
    }

    @Test
    @DisplayName("SAD-48 : modifier un produit sans toucher au seuil ne cree pas de doublon")
    void modificationIdempotente() {
        Produit produit = produitService.creer(formulaire("REF-006", "Goujon", 1, 5));

        produitService.modifier(produit.getId(), formulaire("REF-006", "Goujon renomme", 1, 5));
        produitService.modifier(produit.getId(), formulaire("REF-006", "Goujon re-renomme", 1, 5));

        assertThat(actives(produit.getId())).hasSize(1);
        assertThat(alertes.findAll()).hasSize(1);
    }

    // ---------- Archivage ----------

    @Test
    @DisplayName("SAD-48 : archiver un produit sous seuil resout son alerte")
    void archivageResoutLalerte() {
        Produit produit = produitService.creer(formulaire("REF-007", "Ecrou borgne", 0, 5));
        assertThat(actives(produit.getId())).hasSize(1);

        produitService.archiver(produit.getId());

        assertThat(actives(produit.getId())).isEmpty();
    }

    @Test
    @DisplayName("SAD-48 : reactiver un produit toujours sous seuil releve l'alerte")
    void reactivationReleveLalerte() {
        Produit produit = produitService.creer(formulaire("REF-008", "Vis a bois", 0, 5));
        produitService.archiver(produit.getId());
        assertThat(actives(produit.getId())).isEmpty();

        produitService.reactiver(produit.getId());

        assertThat(actives(produit.getId())).hasSize(1);
    }

    // ---------- Reconciliation ----------

    @Test
    @DisplayName("SAD-48 : la reconciliation leve les alertes manquantes des produits existants")
    void reconciliationRattrapeLexistant() {
        Produit cable = enBase("REF-010", "Cable HDMI", 0, 15);
        Produit souris = enBase("REF-011", "Souris", 9, 10);
        Produit clavier = enBase("REF-012", "Clavier", 40, 10);

        assertThat(alertes.findAll()).isEmpty();

        AlerteStockService.Bilan bilan = alerteService.reconcilier();

        assertThat(bilan.levees()).isEqualTo(2);
        assertThat(bilan.resolues()).isZero();
        assertThat(actives(cable.getId())).hasSize(1);
        assertThat(actives(souris.getId())).hasSize(1);
        assertThat(actives(clavier.getId())).isEmpty();
    }

    @Test
    @DisplayName("SAD-48 : la reconciliation resout les alertes devenues sans objet")
    void reconciliationResoutLesAlertesObsoletes() {
        Produit produit = enBase("REF-013", "Casque", 2, 10);
        alertes.saveAndFlush(new AlerteStock(produit, 2, 10, "Stock faible"));

        // Le stock remonte sans passer par l'application.
        produit.setStockActuel(80);
        produits.saveAndFlush(produit);

        AlerteStockService.Bilan bilan = alerteService.reconcilier();

        assertThat(bilan.resolues()).isEqualTo(1);
        assertThat(actives(produit.getId())).isEmpty();
    }

    @Test
    @DisplayName("SAD-48 : la reconciliation resout l'alerte d'un produit archive")
    void reconciliationIgnoreLesArchives() {
        Produit produit = enBase("REF-014", "Vieux modem", 0, 5);
        alertes.saveAndFlush(new AlerteStock(produit, 0, 5, "Rupture"));

        produit.setArchive(true);
        produits.saveAndFlush(produit);

        AlerteStockService.Bilan bilan = alerteService.reconcilier();

        assertThat(bilan.levees()).isZero();
        assertThat(bilan.resolues()).isEqualTo(1);
        assertThat(actives(produit.getId())).isEmpty();
    }

    @Test
    @DisplayName("SAD-48 : un produit archive sous seuil ne recoit jamais d'alerte")
    void archiveJamaisDAlerte() {
        Produit produit = enBase("REF-015", "Vieux clavier", 0, 5);
        produit.setArchive(true);
        produits.saveAndFlush(produit);

        AlerteStockService.Bilan bilan = alerteService.reconcilier();

        assertThat(bilan.estVide()).isTrue();
        assertThat(alertes.findAll()).isEmpty();
    }

    @Test
    @DisplayName("SAD-48 : relancer la reconciliation sur une base coherente ne change rien")
    void reconciliationIdempotente() {
        enBase("REF-016", "Cable USB", 0, 10);
        enBase("REF-017", "Adaptateur", 30, 10);

        AlerteStockService.Bilan premier = alerteService.reconcilier();
        AlerteStockService.Bilan second = alerteService.reconcilier();

        assertThat(premier.levees()).isEqualTo(1);
        assertThat(second.estVide()).isTrue();
        assertThat(alertes.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("SAD-48 : la reconciliation resout les doublons d'alertes actives d'un produit")
    void reconciliationResoutLesDoublons() {
        Produit produit = enBase("REF-019", "Ruban adhesif", 1, 5);
        alertes.saveAndFlush(new AlerteStock(produit, 1, 5, "Premiere alerte"));
        alertes.saveAndFlush(new AlerteStock(produit, 1, 5, "Deuxieme alerte"));

        AlerteStockService.Bilan bilan = alerteService.reconcilier();

        assertThat(bilan.levees()).isZero();
        assertThat(bilan.resolues()).isEqualTo(1);
        assertThat(actives(produit.getId())).hasSize(1);
    }

    @Test
    @DisplayName("SAD-48 : verifier resout les doublons d'alertes actives d'un produit")
    void verifierResoutLesDoublons() {
        Produit produit = produitService.creer(formulaire("REF-020", "Crayon", 1, 5));
        alertes.saveAndFlush(new AlerteStock(produit, 1, 5, "Doublon"));

        assertThat(actives(produit.getId())).hasSize(2);

        alerteService.verifier(produit);

        assertThat(actives(produit.getId())).hasSize(1);
    }

    @Test
    @DisplayName("SAD-48 : la regle d'une seule alerte active par produit est respectee")
    void uneSeuleAlerteActiveParProduit() {
        Produit produit = produitService.creer(formulaire("REF-018", "Disque dur", 1, 5));

        alerteService.reconcilier();
        alerteService.verifier(produit);
        alerteService.reconcilier();

        assertThat(actives(produit.getId())).hasSize(1);
    }
}
