package ma.isga.stockflow;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Export CSV des indicateurs du tableau de bord (SAD-45 / US-37).
 * Chaque test correspond a un critere d'acceptation du ticket.
 */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ExportIndicateursWebTest {

    private static final String CHEMIN = "/tableau-de-bord/export.csv";

    /** Compte reel, necessaire pour afficher le tableau de bord lui-meme. */
    private static final String GESTIONNAIRE = "gestion@stockflow.ma";

    @Autowired private MockMvc mvc;
    @Autowired private ma.isga.stockflow.service.UtilisateurService utilisateurs;
    @Autowired private AlerteStockRepository alertes;
    @Autowired private MouvementStockRepository mouvements;
    @Autowired private CommandeRepository commandes;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    private Fournisseur fournisseur;

    /**
     * Trois produits actifs, un archive, deux alertes dont une resolue, et
     * quatre commandes dont deux seulement sont en cours. Chaque indicateur
     * attend donc une valeur differente des autres : un test qui passe ne
     * peut pas le faire par coincidence.
     */
    @BeforeEach
    void jeuDeDonnees() {
        mouvements.deleteAll();
        alertes.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur f = new Fournisseur();
        f.setNom("Atlas");
        f.setEmail("contact@atlas.ma");
        fournisseur = fournisseurs.saveAndFlush(f);

        // 3 x 100,00 + 2 x 250,50 + 0 x 40,00 = 801,00
        Produit vis = produit("REF-001", "Vis", "100.00", 3, 5);
        Produit ecrou = produit("REF-002", "Ecrou", "250.50", 2, 1);
        produit("REF-003", "Boulon", "40.00", 0, 2);

        Produit archive = new Produit("REF-004", "Ancien", new BigDecimal("999.00"), 7, 1, fournisseur);
        archive.setArchive(true);
        produits.saveAndFlush(archive);

        alertes.saveAndFlush(new AlerteStock(vis, 3, 5, "Stock faible"));
        AlerteStock resolue = new AlerteStock(ecrou, 0, 1, "Rupture");
        resolue.resoudre();
        alertes.saveAndFlush(resolue);

        commande("CMD-001", StatutCommande.EN_ATTENTE);
        commande("CMD-002", StatutCommande.VALIDEE);
        commande("CMD-003", StatutCommande.LIVREE);
        commande("CMD-004", StatutCommande.ANNULEE);

        creerGestionnaire();
    }

    /**
     * Cree un compte reel et neutralise son mot de passe provisoire.
     *
     * <p>L'export n'a besoin d'aucun compte en base, mais la page du tableau
     * de bord affiche le nom de l'utilisateur connecte : sans ce compte, le
     * rendu echouerait. Sans le changement de mot de passe,
     * FiltreChangementMotDePasse redirigerait la requete.</p>
     */
    private void creerGestionnaire() {
        if (utilisateurs.parEmail(GESTIONNAIRE).isPresent()) {
            return;
        }
        ma.isga.stockflow.dto.UtilisateurForm form = new ma.isga.stockflow.dto.UtilisateurForm();
        form.setNom("Salma Bennani");
        form.setEmail(GESTIONNAIRE);
        form.setRole(ma.isga.stockflow.model.Role.GESTIONNAIRE);
        form.setActif(true);
        form.setMotDePasse("Provisoire2026");
        utilisateurs.creer(form);
        utilisateurs.changerMotDePasse(GESTIONNAIRE, "Provisoire2026", "Gestion2026", "Gestion2026");
    }

    private Produit produit(String reference, String nom, String prix, int stock, int seuil) {
        return produits.saveAndFlush(
                new Produit(reference, nom, new BigDecimal(prix), stock, seuil, fournisseur));
    }

    private void commande(String numero, StatutCommande statut) {
        Commande c = new Commande();
        c.setNumero(numero);
        c.setFournisseur(fournisseur);
        c.setDateCommande(LocalDate.now());
        c.setStatut(statut);
        commandes.saveAndFlush(c);
    }

    private List<String> lignes(MvcResult resultat) throws Exception {
        String csv = new String(resultat.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return csv.lines().toList();
    }

    private MvcResult exporter() throws Exception {
        return mvc.perform(get(CHEMIN)).andExpect(status().isOk()).andReturn();
    }

    // ---------- Indicateurs exportes ----------

    @Test
    @DisplayName("US-37 : le fichier contient les quatre indicateurs du ticket, dans l'ordre")
    @WithMockUser(roles = "GESTIONNAIRE")
    void quatreIndicateursAttendus() throws Exception {
        List<String> lignes = lignes(exporter());

        assertThat(lignes).hasSize(6); // en-tete + date de generation + 4 indicateurs
        assertThat(lignes.get(0)).isEqualTo("﻿Indicateur;Valeur");
        assertThat(lignes.subList(2, 6)).containsExactly(
                "Nombre de produits;3",
                "Valeur totale du stock;801,00",
                "Nombre d'alertes actives;1",
                "Nombre de commandes en cours;2");
    }

    @Test
    @DisplayName("US-37 : un produit archive ne compte pas dans le nombre de produits")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitArchiveExclu() throws Exception {
        List<String> lignes = lignes(exporter());

        // Le catalogue contient quatre produits, dont un archive.
        assertThat(produits.count()).isEqualTo(4);
        assertThat(lignes).contains("Nombre de produits;3");
    }

    @Test
    @DisplayName("US-37 : seules les alertes non resolues sont comptees")
    @WithMockUser(roles = "GESTIONNAIRE")
    void alertesResoluesExclues() throws Exception {
        assertThat(alertes.count()).isEqualTo(2);
        assertThat(lignes(exporter())).contains("Nombre d'alertes actives;1");
    }

    @Test
    @DisplayName("US-37 : une commande livree ou annulee n'est plus en cours")
    @WithMockUser(roles = "GESTIONNAIRE")
    void commandesTermineesExclues() throws Exception {
        assertThat(commandes.count()).isEqualTo(4);
        assertThat(lignes(exporter())).contains("Nombre de commandes en cours;2");
    }

    @Test
    @DisplayName("US-37 : la valeur du stock est un montant a deux decimales")
    @WithMockUser(roles = "GESTIONNAIRE")
    void valeurDuStockFormatee() throws Exception {
        assertThat(lignes(exporter())).contains("Valeur totale du stock;801,00");
    }

    @Test
    @DisplayName("US-37 : les indicateurs suivent l'etat reel des donnees")
    @WithMockUser(roles = "GESTIONNAIRE")
    void indicateursDynamiques() throws Exception {
        produit("REF-005", "Rondelle", "10.00", 4, 1);
        commande("CMD-005", StatutCommande.EN_ATTENTE);

        List<String> lignes = lignes(exporter());

        assertThat(lignes).contains(
                "Nombre de produits;4",
                "Valeur totale du stock;841,00",
                "Nombre de commandes en cours;3");
    }

    // ---------- Date et heure de generation ----------

    @Test
    @DisplayName("US-37 : la date et l'heure de generation figurent dans le fichier")
    @WithMockUser(roles = "GESTIONNAIRE")
    void dateDeGenerationDansLeFichier() throws Exception {
        LocalDateTime avant = LocalDateTime.now().minusMinutes(1);
        List<String> lignes = lignes(exporter());
        LocalDateTime apres = LocalDateTime.now().plusMinutes(1);

        String ligne = lignes.get(1);
        assertThat(ligne).startsWith("Date de generation;");

        String valeur = ligne.substring("Date de generation;".length());
        LocalDateTime generation =
                LocalDateTime.parse(valeur, DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        assertThat(generation).isBetween(avant, apres);
    }

    // ---------- En-tetes et encodage ----------

    @Test
    @DisplayName("US-37 : la reponse declare un telechargement CSV horodate")
    @WithMockUser(roles = "GESTIONNAIRE")
    void entetesTelechargement() throws Exception {
        mvc.perform(get(CHEMIN))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.matchesPattern(
                                "attachment; filename=\"stockflow_indicateurs_\\d{8}_\\d{4}\\.csv\"")));
    }

    @Test
    @DisplayName("US-37 : le fichier commence par un BOM, pour s'ouvrir dans Excel")
    @WithMockUser(roles = "GESTIONNAIRE")
    void bomPresent() throws Exception {
        byte[] octets = exporter().getResponse().getContentAsByteArray();

        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
    }

    // ---------- Acces ----------

    @Test
    @DisplayName("US-37 : un administrateur peut aussi exporter les indicateurs")
    @WithMockUser(roles = "ADMINISTRATEUR")
    void administrateurPeutExporter() throws Exception {
        assertThat(lignes(exporter())).contains("Nombre de produits;3");
    }

    @Test
    @DisplayName("US-37 : un visiteur anonyme est renvoye vers la connexion")
    void anonymeRedirige() throws Exception {
        mvc.perform(get(CHEMIN)).andExpect(status().is3xxRedirection());
    }

    // ---------- Acces depuis la page ----------

    @Test
    @DisplayName("US-37 : le tableau de bord propose le telechargement")
    @WithMockUser(username = GESTIONNAIRE, roles = "GESTIONNAIRE")
    void boutonSurLeTableauDeBord() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(org.hamcrest.Matchers.containsString(CHEMIN)));
    }
}
