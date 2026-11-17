package ma.isga.stockflow;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommandeWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;

    private Long atlasId;
    private Long novaId;
    private Long clavierId;
    private Long sourisId;
    private Long ecranId;

    @BeforeEach
    void initialiser() {
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        Fournisseur atlas = fournisseur("Atlas Fournitures");
        Fournisseur nova = fournisseur("Nova Distribution");
        atlasId = atlas.getId();
        novaId = nova.getId();

        clavierId = produit("REF-001", "Clavier mecanique", "349.90", atlas).getId();
        sourisId = produit("REF-002", "Souris optique", "99.00", atlas).getId();
        ecranId = produit("REF-003", "Ecran 27 pouces", "1899.00", nova).getId();
        Produit casque = produit("REF-004", "Casque audio", "249.50", atlas);
        casque.setArchive(true);
        produits.save(casque);
    }

    private Fournisseur fournisseur(String nom) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setEmail(nom.toLowerCase().replace(" ", ".") + "@stockflow.ma");
        return fournisseurs.save(f);
    }

    private Produit produit(String reference, String nom, String prix, Fournisseur fournisseur) {
        return produits.save(new Produit(reference, nom, new BigDecimal(prix), 20, 5, fournisseur));
    }

    @Test
    @DisplayName("US-18 : un visiteur anonyme est redirige vers la connexion")
    void anonymeRedirige() throws Exception {
        mvc.perform(get("/commandes/nouveau")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/commandes/produits").param("fournisseurId", atlasId.toString()))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("US-18 : le formulaire de creation est accessible et alimente")
    @WithMockUser(roles = "GESTIONNAIRE")
    void formulaireCreation() throws Exception {
        mvc.perform(get("/commandes/nouveau"))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/formulaire"))
                .andExpect(model().attributeExists("form", "fournisseurs", "produits"))
                .andExpect(content().string(containsString("Nouvelle commande")))
                .andExpect(content().string(containsString("Choisir un fournisseur")))
                .andExpect(content().string(containsString("Ajouter une ligne")));
    }

    @Test
    @DisplayName("US-18 : l'endpoint produit ne renvoie que les produits actifs du fournisseur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitsDuFournisseur() throws Exception {
        mvc.perform(get("/commandes/produits").param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].reference").value("REF-001"))
                .andExpect(jsonPath("$[1].reference").value("REF-002"));

        mvc.perform(get("/commandes/produits").param("fournisseurId", novaId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(ecranId));
    }

    @Test
    @DisplayName("US-18 : une creation valide enregistre les lignes, le statut et le montant")
    @WithMockUser(roles = "GESTIONNAIRE")
    void creationValide() throws Exception {
        mvc.perform(post("/commandes/nouveau").with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "2")
                        .param("lignes[0].prixUnitaire", "349.90")
                        .param("lignes[1].produitId", sourisId.toString())
                        .param("lignes[1].quantite", "3")
                        .param("lignes[1].prixUnitaire", "99.00"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageSucces", containsString("Commande CMD-")));

        assertThat(commandes.count()).isEqualTo(1);
        Commande cree = commandes.findAll().get(0);
        assertThat(cree.getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
        assertThat(cree.getMontant()).isEqualByComparingTo("996.80");
        assertThat(cree.getLignes()).hasSize(2);
    }

    @Test
    @DisplayName("US-18 : une commande sans ligne est refusee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void ligneObligatoire() throws Exception {
        mvc.perform(post("/commandes/nouveau").with(csrf())
                        .param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form", "lignes"))
                .andExpect(content().string(containsString("Au moins une ligne est obligatoire.")));
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : une quantite ou un prix invalide est refuse")
    @WithMockUser(roles = "GESTIONNAIRE")
    void quantiteEtPrixInvalides() throws Exception {
        mvc.perform(post("/commandes/nouveau").with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "0")
                        .param("lignes[0].prixUnitaire", "-5.00"))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/formulaire"))
                .andExpect(model().attributeHasFieldErrors("form",
                        "lignes[0].quantite", "lignes[0].prixUnitaire"));
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : un produit etranger au fournisseur est refuse cote serveur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitAutreFournisseurRefuse() throws Exception {
        mvc.perform(post("/commandes/nouveau").with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].produitId", ecranId.toString())
                        .param("lignes[0].quantite", "1")
                        .param("lignes[0].prixUnitaire", "1899.00"))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/formulaire"))
                .andExpect(model().attribute("messageErreur",
                        containsString("n'est pas proposable")));
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : un POST sans jeton CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequis() throws Exception {
        mvc.perform(post("/commandes/nouveau")
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "1")
                        .param("lignes[0].prixUnitaire", "349.90"))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/login?expiree"));
        assertThat(commandes.count()).isZero();
    }
}
