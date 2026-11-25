package ma.isga.stockflow;

import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.LigneCommande;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.AlerteStockService;
import ma.isga.stockflow.service.CommandeService;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Regles de calcul des commandes, isolees de Spring et de la base. */
@Tag("unitaire")
@ExtendWith(MockitoExtension.class)
class CommandeCalculTest {

    @Mock private CommandeRepository commandes;
    @Mock private FournisseurRepository fournisseurs;
    @Mock private ProduitRepository produits;
    @Mock private MouvementStockRepository mouvements;
    @Mock private ExportCsvService exportCsv;
    @Mock private AlerteStockService alertes;

    private CommandeService service;

    @BeforeEach
    void initialiser() {
        service = new CommandeService(commandes, fournisseurs, produits,
                mouvements, exportCsv, alertes);
    }

    private Fournisseur fournisseur() {
        Fournisseur fournisseur = mock(Fournisseur.class);
        lenient().when(fournisseur.getId()).thenReturn(1L);
        lenient().when(fournisseur.getNom()).thenReturn("Atlas");
        lenient().when(fournisseur.isArchive()).thenReturn(false);
        return fournisseur;
    }

    private Produit produit(String reference, String nom) {
        Produit produit = mock(Produit.class);
        lenient().when(produit.getId()).thenReturn(10L);
        lenient().when(produit.getReference()).thenReturn(reference);
        lenient().when(produit.getNom()).thenReturn(nom);
        lenient().when(produit.isArchive()).thenReturn(false);
        return produit;
    }

    private LigneCommandeForm ligne(long produitId, int quantite, String prix) {
        LigneCommandeForm ligne = new LigneCommandeForm();
        ligne.setProduitId(produitId);
        ligne.setQuantite(quantite);
        ligne.setPrixUnitaire(new BigDecimal(prix));
        return ligne;
    }

    private CommandeForm formulaire(LigneCommandeForm... lignes) {
        CommandeForm form = new CommandeForm();
        form.setFournisseurId(1L);
        form.setLignes(new ArrayList<>(List.of(lignes)));
        return form;
    }

    private void fournisseurEtProduitDisponibles(Fournisseur fournisseur, Produit produit) {
        when(fournisseurs.findById(1L)).thenReturn(Optional.of(fournisseur));
        when(produits.findByIdAndFournisseurId(10L, 1L)).thenReturn(Optional.of(produit));
    }

    @Test
    @DisplayName("Chaque ligne calcule son total et reprend la designation du produit")
    void totalParLigne() {
        Produit clavier = produit("REF-001", "Clavier mecanique");
        Commande commande = new Commande();
        LigneCommande ligne = commande.ajouterLigne(clavier, 2, new BigDecimal("349.90"));

        assertThat(ligne.getTotalLigne()).isEqualByComparingTo("699.80");
        assertThat(ligne.getDesignation()).isEqualTo("Clavier mecanique");

        ligne.mettreAJour(clavier, 3, new BigDecimal("99.95"));
        assertThat(ligne.getTotalLigne()).isEqualByComparingTo("299.85");
        assertThat(commande.ajouterLigne(clavier, 2, null).getTotalLigne())
                .isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Le total de la commande additionne les lignes et arrondit au centime")
    void totalCommandeEtArrondi() {
        Produit clavier = produit("REF-001", "Clavier mecanique");
        Commande commande = new Commande();
        commande.ajouterLigne(clavier, 1, new BigDecimal("0.005"));
        commande.ajouterLigne(clavier, 1, new BigDecimal("10.004"));
        commande.recalculerMontant();

        assertThat(commande.getMontant()).isEqualByComparingTo("10.01");
        assertThat(commande.getMontant().scale()).isEqualTo(2);
    }

    @Test
    @DisplayName("La numerotation annuelle saute les numeros deja utilises")
    void numerotationAnnuelle() {
        Fournisseur atlas = fournisseur();
        Produit clavier = produit("REF-001", "Clavier mecanique");
        fournisseurEtProduitDisponibles(atlas, clavier);
        when(commandes.count()).thenReturn(2L);
        String prefixe = "CMD-" + LocalDate.now().getYear() + "-";
        when(commandes.existsByNumero(prefixe + "0003")).thenReturn(true);
        when(commandes.saveAndFlush(any(Commande.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Commande cree = service.creer(formulaire(ligne(10L, 1, "349.90")));

        assertThat(cree.getNumero()).isEqualTo(prefixe + "0004");
        assertThat(cree.getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("Un produit d'un autre fournisseur est refuse")
    void produitEtrangerRefuse() {
        Fournisseur atlas = fournisseur();
        when(fournisseurs.findById(1L)).thenReturn(Optional.of(atlas));
        when(produits.findByIdAndFournisseurId(10L, 1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.creer(formulaire(ligne(10L, 1, "349.90"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");
    }

    @Test
    @DisplayName("Un produit archive et un fournisseur archive ne sont pas proposables")
    void coherenceFournisseurEtProduit() {
        Fournisseur atlas = fournisseur();
        Produit casque = produit("REF-004", "Casque audio");
        when(casque.isArchive()).thenReturn(true);
        fournisseurEtProduitDisponibles(atlas, casque);

        assertThatThrownBy(() -> service.creer(formulaire(ligne(10L, 1, "249.50"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");

        when(atlas.isArchive()).thenReturn(true);
        assertThatThrownBy(() -> service.creer(formulaire(ligne(10L, 1, "249.50"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("archive");
    }

    @Test
    @DisplayName("L'export de detail resume chaque ligne avec son sous-total")
    void recapitulationDesLignes() {
        Fournisseur atlas = fournisseur();
        Produit clavier = produit("REF-001", "Clavier mecanique");
        Commande commande = new Commande();
        commande.setNumero("CMD-2026-0001");
        commande.setDateCommande(LocalDate.of(2026, 11, 25));
        commande.setFournisseur(atlas);
        commande.setStatut(StatutCommande.EN_ATTENTE);
        commande.ajouterLigne(clavier, 2, new BigDecimal("349.90"));
        commande.recalculerMontant();

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        service.ecrireDetailCsv(commande, sortie);
        String csv = sortie.toString(StandardCharsets.UTF_8);

        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("Référence produit;Nom;Quantité commandée;Prix unitaire;Sous-total");
        assertThat(csv).contains("REF-001;Clavier mecanique;2;349,90;699,80");
        assertThat(csv).contains("Montant total;699,80");
    }

    @Test
    @DisplayName("Seule une commande en attente reste modifiable")
    void modifiableUniquementEnAttente() {
        Commande commande = new Commande();
        commande.setStatut(StatutCommande.EN_ATTENTE);
        assertThat(commande.estModifiable()).isTrue();

        commande.setStatut(StatutCommande.VALIDEE);
        assertThat(commande.estModifiable()).isFalse();
    }
}
