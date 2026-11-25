package ma.isga.stockflow;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Scenarios web de l'annulation des commandes, sur la base H2 des tests. */
@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommandeAnnulationWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;
    @Autowired private MouvementStockRepository mouvements;

    private Fournisseur atlas;
    private Produit clavier;

    @BeforeEach
    void initialiser() {
        mouvements.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        atlas = new Fournisseur();
        atlas.setNom("Atlas Fournitures");
        atlas.setEmail("contact@atlas.ma");
        atlas = fournisseurs.save(atlas);
        clavier = produits.save(new Produit("REF-001", "Clavier mecanique",
                new BigDecimal("349.90"), 20, 5, atlas));
    }

    private Commande commande(StatutCommande statut) {
        Commande commande = new Commande();
        commande.setNumero("CMD-ANNULATION-" + System.nanoTime());
        commande.setFournisseur(atlas);
        commande.setDateCommande(LocalDate.now());
        commande.setStatut(statut);
        commande.ajouterLigne(clavier, 1, new BigDecimal("349.90"));
        commande.recalculerMontant();
        return commandes.saveAndFlush(commande);
    }

    @Test
    @DisplayName("Une commande en attente est annulee avec son motif, sans mouvement de stock")
    @WithMockUser(roles = "GESTIONNAIRE")
    void annulationCommandeEnAttente() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "  Erreur de saisie  "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageSucces", containsString("annulee avec succes")));

        Commande annulee = commandes.findById(commande.getId()).orElseThrow();
        assertThat(annulee.getStatut()).isEqualTo(StatutCommande.ANNULEE);
        assertThat(annulee.getMotifAnnulation()).isEqualTo("Erreur de saisie");
        assertThat(mouvements.count()).isZero();
    }

    @Test
    @DisplayName("Une commande validee peut encore etre annulee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void annulationCommandeValidee() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "Besoin annule"))
                .andExpect(status().is3xxRedirection());

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.ANNULEE);
        assertThat(mouvements.count()).isZero();
    }

    @Test
    @DisplayName("Une commande livree ne peut pas etre annulee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void annulationCommandeLivreeRefusee() throws Exception {
        Commande commande = commande(StatutCommande.LIVREE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "Trop tard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messageErreur", containsString("en attente ou validees")));

        Commande inchangee = commandeRechargee(commande.getId());
        assertThat(inchangee.getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(inchangee.getMotifAnnulation()).isNull();
    }

    @Test
    @DisplayName("Un motif vide ou trop long est refuse sans modifier la commande")
    @WithMockUser(roles = "GESTIONNAIRE")
    void motifObligatoireEtLimite() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "   "))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messageErreur", containsString("obligatoire")));

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "x".repeat(501)))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messageErreur", containsString("500")));

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("Un POST d'annulation sans jeton CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequis() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId())
                        .param("motif", "Erreur de saisie"))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/login?expiree"));

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("Un visiteur anonyme ne peut pas annuler une commande")
    void anonymeRedirige() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE);

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "Erreur de saisie"))
                .andExpect(status().is3xxRedirection());

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("Le detail affiche le motif et le formulaire d'annulation disparait apres annulation")
    @WithMockUser(roles = "GESTIONNAIRE")
    void detailApresAnnulation() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE);
        mvc.perform(get("/commandes/{id}", commande.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Annuler la commande")));

        mvc.perform(post("/commandes/{id}/annuler", commande.getId()).with(csrf())
                        .param("motif", "Changement de besoin"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/commandes/{id}", commande.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Changement de besoin")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Confirmer l'annulation"))));
    }

    @Test
    @DisplayName("Une commande annulee apparait dans le filtre par statut")
    @WithMockUser(roles = "GESTIONNAIRE")
    void filtrageDesCommandesAnnulees() throws Exception {
        commande(StatutCommande.EN_ATTENTE);
        Commande annulee = commande(StatutCommande.ANNULEE);

        mvc.perform(get("/commandes").param("statut", "ANNULEE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Annulée")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .model().attribute("commandes", org.hamcrest.Matchers.hasSize(1)));

        assertThat(commandeRechargee(annulee.getId()).getStatut()).isEqualTo(StatutCommande.ANNULEE);
    }

    private Commande commandeRechargee(Long id) {
        return commandes.findById(id).orElseThrow();
    }
}
