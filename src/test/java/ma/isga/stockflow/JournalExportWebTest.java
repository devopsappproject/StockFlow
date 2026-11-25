package ma.isga.stockflow;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.JournalExport;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.JournalExportRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.repository.UtilisateurRepository;
import ma.isga.stockflow.service.JournalExportService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class JournalExportWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private JournalExportRepository journal;
    @Autowired private JournalExportService service;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;
    @Autowired private MouvementStockRepository mouvements;
    @Autowired private UtilisateurRepository comptes;

    private Long commandeId;

    @BeforeEach
    void initialiser() {
        journal.deleteAll();
        mouvements.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        fournisseurs.save(atlas);

        Produit clavier = produits.save(new Produit("REF-TRACE-1", "Clavier",
                new BigDecimal("349.90"), 10, 2, atlas));
        produits.save(new Produit("REF-TRACE-2", "Souris",
                new BigDecimal("99.00"), 10, 2, atlas));

        Commande commande = new Commande();
        commande.setNumero("CMD-TRACE-1");
        commande.setFournisseur(atlas);
        commande.setDateCommande(LocalDate.now());
        commande.ajouterLigne(clavier, 1, new BigDecimal("349.90"));
        commande.recalculerMontant();
        commandeId = commandes.saveAndFlush(commande).getId();
    }

    @Test
    @DisplayName("Un administrateur consulte la liste des exports avec toutes les colonnes")
    @WithMockUser(username = "admin.journal@stockflow.ma", roles = "ADMINISTRATEUR")
    void consultationAdministrateur() throws Exception {
        service.enregistrer("salma@stockflow.ma", "produits", 8);

        mvc.perform(get("/administration/exports"))
                .andExpect(status().isOk())
                .andExpect(view().name("administration/exports"))
                .andExpect(content().string(containsString("Journal des exports")))
                .andExpect(content().string(containsString("Utilisateur")))
                .andExpect(content().string(containsString("Module")))
                .andExpect(content().string(containsString("Lignes exportees")))
                .andExpect(content().string(containsString("salma@stockflow.ma")))
                .andExpect(content().string(containsString("produits")))
                .andExpect(content().string(containsString("12 mois")));
    }

    @Test
    @DisplayName("Un gestionnaire ne peut pas consulter le journal des exports")
    @WithMockUser(username = "salma@stockflow.ma", roles = "GESTIONNAIRE")
    void consultationGestionnaireInterdite() throws Exception {
        mvc.perform(get("/administration/exports")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Un visiteur anonyme est renvoye vers la connexion")
    void consultationAnonyme() throws Exception {
        mvc.perform(get("/administration/exports")).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("Chaque export de produits est trace avec son utilisateur, module et nombre de lignes")
    @WithMockUser(username = "salma@stockflow.ma", roles = "GESTIONNAIRE")
    void traceExportProduits() throws Exception {
        mvc.perform(get("/produits/export.csv")).andExpect(status().isOk());

        JournalExport trace = journal.findAll().get(0);
        assertThat(trace.getUtilisateur()).isEqualTo("salma@stockflow.ma");
        assertThat(trace.getModule()).isEqualTo("produits");
        assertThat(trace.getNombreLignes()).isEqualTo(2);
        assertThat(trace.getDate()).isNotNull();
    }

    @Test
    @DisplayName("Chaque export de commandes est trace avec le nombre de commandes")
    @WithMockUser(username = "salma@stockflow.ma", roles = "GESTIONNAIRE")
    void traceExportCommandes() throws Exception {
        mvc.perform(get("/commandes/export.csv")).andExpect(status().isOk());

        JournalExport trace = journal.findAll().get(0);
        assertThat(trace.getUtilisateur()).isEqualTo("salma@stockflow.ma");
        assertThat(trace.getModule()).isEqualTo("commandes");
        assertThat(trace.getNombreLignes()).isEqualTo(1);
    }

    @Test
    @DisplayName("Chaque export de detail de commande est trace avec le nombre de lignes")
    @WithMockUser(username = "salma@stockflow.ma", roles = "GESTIONNAIRE")
    void traceExportDetailCommande() throws Exception {
        mvc.perform(get("/commandes/{id}/export.csv", commandeId)).andExpect(status().isOk());

        JournalExport trace = journal.findAll().get(0);
        assertThat(trace.getUtilisateur()).isEqualTo("salma@stockflow.ma");
        assertThat(trace.getModule()).isEqualTo("commande-CMD-TRACE-1");
        assertThat(trace.getNombreLignes()).isEqualTo(1);
    }

    @Test
    @DisplayName("Chaque export d'utilisateurs est trace apres l'ecriture du flux")
    @WithMockUser(username = "admin.journal@stockflow.ma", roles = "ADMINISTRATEUR")
    void traceExportUtilisateurs() throws Exception {
        int attendu = (int) comptes.count();

        MvcResult initial = mvc.perform(get("/utilisateurs/export")).andReturn();
        if (initial.getRequest().isAsyncStarted()) {
            mvc.perform(asyncDispatch(initial)).andExpect(status().isOk());
        }

        JournalExport trace = journal.findAll().get(0);
        assertThat(trace.getUtilisateur()).isEqualTo("admin.journal@stockflow.ma");
        assertThat(trace.getModule()).isEqualTo("utilisateurs");
        assertThat(trace.getNombreLignes()).isEqualTo(attendu);
    }
}
