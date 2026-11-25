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
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@Tag("integration")
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CommandeWebTest {

    @Autowired private MockMvc mvc;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;
    @Autowired private MouvementStockRepository mouvementsStock;

    private Fournisseur atlas;
    private Fournisseur nova;
    private Produit clavier;
    private Produit souris;
    private Produit ecran;
    private Long atlasId;
    private Long clavierId;
    private Long sourisId;
    private Long ecranId;

    @BeforeEach
    void initialiser() {
        mouvementsStock.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        atlas = fournisseur("Atlas Fournitures");
        nova = fournisseur("Nova Distribution");
        atlasId = atlas.getId();

        clavier = produit("REF-001", "Clavier mecanique", "349.90", atlas);
        souris = produit("REF-002", "Souris optique", "99.00", atlas);
        ecran = produit("REF-003", "Ecran 27 pouces", "1899.00", nova);
        clavierId = clavier.getId();
        sourisId = souris.getId();
        ecranId = ecran.getId();
        Produit casque = produit("REF-004", "Casque audio", "249.50", atlas);
        casque.setArchive(true);
        produits.save(casque);
    }

    private Commande commandeEnAttente() {
        return commande(StatutCommande.EN_ATTENTE);
    }

    private Commande commande(StatutCommande statut) {
        return commande(statut, true);
    }

    private Commande commande(StatutCommande statut, boolean avecSouris) {
        Commande commande = new Commande();
        commande.setNumero("CMD-TEST-" + System.nanoTime());
        commande.setFournisseur(atlas);
        commande.setDateCommande(java.time.LocalDate.now());
        commande.setStatut(statut);
        commande.ajouterLigne(clavier, 1, new BigDecimal("349.90"));
        if (avecSouris) {
            commande.ajouterLigne(souris, 1, new BigDecimal("99.00"));
        }
        commande.recalculerMontant();
        return commandes.saveAndFlush(commande);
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
    @DisplayName("US-18 : le formulaire affiche les produits actifs du fournisseur choisi")
    @WithMockUser(roles = "GESTIONNAIRE")
    void produitsDuFournisseur() throws Exception {
        mvc.perform(get("/commandes/nouveau").param("fournisseurId", atlasId.toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/formulaire"))
                .andExpect(content().string(containsString("REF-001 - Clavier mecanique")))
                .andExpect(content().string(containsString("REF-002 - Souris optique")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        containsString("REF-003 - Ecran 27 pouces"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        containsString("REF-004 - Casque audio"))));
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

    @Test
    @DisplayName("US-19 : un visiteur anonyme ne peut pas ouvrir le formulaire de modification")
    void modificationAnonymeRedirige() throws Exception {
        Commande commande = commandeEnAttente();
        mvc.perform(get("/commandes/{id}/modifier", commande.getId()))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("US-19 : le formulaire de modification est accessible et pré-remplit les lignes")
    @WithMockUser(roles = "GESTIONNAIRE")
    void formulaireModificationAccessible() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(get("/commandes/{id}/modifier", commande.getId()))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/modifier"))
                .andExpect(model().attributeExists("form", "commande", "produits"))
                .andExpect(content().string(containsString("Modifier la commande")))
                .andExpect(content().string(containsString("REF-001 - Clavier mecanique")))
                .andExpect(content().string(containsString("lignes[0].id")));
    }

    @Test
    @DisplayName("US-19 : une commande non en attente n'est ni affichable ni modifiable")
    @WithMockUser(roles = "GESTIONNAIRE")
    void commandeNonEnAttenteNonModifiable() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(get("/commandes/{id}/modifier", commande.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageErreur",
                        containsString("Seules les commandes en attente")));

        mvc.perform(post("/commandes/{id}/modifier", commande.getId()).with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", commande.getLignes().get(0).getId().toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "5")
                        .param("lignes[0].prixUnitaire", "349.90"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messageErreur",
                        containsString("Seules les commandes en attente")));

        assertThat(commandeRechargee(commande.getId()).getMontant())
                .isEqualByComparingTo("448.90");
    }

    @Test
    @DisplayName("US-19 : une modification valide conserve la ligne, supprime les autres et recalcule le total")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationValideRecalculeMontant() throws Exception {
        Commande commande = commandeEnAttente();
        Long idClavier = commande.getLignes().get(0).getId();

        mvc.perform(post("/commandes/{id}/modifier", commande.getId()).with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", idClavier.toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "3")
                        .param("lignes[0].prixUnitaire", "349.90"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageSucces",
                        containsString("modifiee avec succes")));

        Commande rechargee = commandeRechargee(commande.getId());
        assertThat(rechargee.getLignes()).hasSize(1);
        assertThat(rechargee.getLignes().get(0).getId()).isEqualTo(idClavier);
        assertThat(rechargee.getLignes().get(0).getQuantite()).isEqualTo(3);
        assertThat(rechargee.getMontant()).isEqualByComparingTo("1049.70");
    }

    @Test
    @DisplayName("US-19 : une nouvelle ligne peut etre ajoutee a une commande en attente")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationAjouteUneLigne() throws Exception {
        Commande commande = commande(StatutCommande.EN_ATTENTE, false);
        Long idClavier = commande.getLignes().get(0).getId();

        mvc.perform(post("/commandes/{id}/modifier", commande.getId()).with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", idClavier.toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "1")
                        .param("lignes[0].prixUnitaire", "349.90")
                        .param("lignes[1].produitId", sourisId.toString())
                        .param("lignes[1].quantite", "2")
                        .param("lignes[1].prixUnitaire", "99.00"))
                .andExpect(status().is3xxRedirection());

        Commande rechargee = commandeRechargee(commande.getId());
        assertThat(rechargee.getLignes()).hasSize(2);
        assertThat(rechargee.getLignes().get(0).getId()).isEqualTo(idClavier);
        assertThat(rechargee.getMontant()).isEqualByComparingTo("547.90");
    }

    @Test
    @DisplayName("US-19 : une quantite invalide reaffiche le formulaire sans rien enregistrer")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationQuantiteInvalide() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/modifier", commande.getId()).with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", commande.getLignes().get(0).getId().toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "0")
                        .param("lignes[0].prixUnitaire", "349.90"))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/modifier"))
                .andExpect(model().attributeHasFieldErrors("form", "lignes[0].quantite"));

        assertThat(commandeRechargee(commande.getId()).getMontant())
                .isEqualByComparingTo("448.90");
    }

    @Test
    @DisplayName("US-19 : un produit d'un autre fournisseur est refuse cote serveur")
    @WithMockUser(roles = "GESTIONNAIRE")
    void modificationProduitEtrangerRefuse() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/modifier", commande.getId()).with(csrf())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", commande.getLignes().get(0).getId().toString())
                        .param("lignes[0].produitId", ecranId.toString())
                        .param("lignes[0].quantite", "1")
                        .param("lignes[0].prixUnitaire", "1899.00"))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/modifier"))
                .andExpect(model().attribute("messageErreur",
                        containsString("n'est pas proposable")));

        assertThat(commandeRechargee(commande.getId()).getMontant())
                .isEqualByComparingTo("448.90");
    }

    @Test
    @DisplayName("US-19 : un POST sans jeton CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequisModification() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/modifier", commande.getId())
                        .param("fournisseurId", atlasId.toString())
                        .param("lignes[0].id", commande.getLignes().get(0).getId().toString())
                        .param("lignes[0].produitId", clavierId.toString())
                        .param("lignes[0].quantite", "2")
                        .param("lignes[0].prixUnitaire", "349.90"))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/login?expiree"));

        assertThat(commandeRechargee(commande.getId()).getMontant())
                .isEqualByComparingTo("448.90");
    }

    @Test
    @DisplayName("US-20 : valider une commande en attente la passe a VALIDEE")
    @WithMockUser(roles = "GESTIONNAIRE")
    void validationCommandeEnAttente() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/valider", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageSucces",
                        containsString("validee avec succes")));

        assertThat(commandeRechargee(commande.getId()).getStatut())
                .isEqualTo(StatutCommande.VALIDEE);
    }

    @Test
    @DisplayName("US-20 : une commande deja validee ne peut pas etre validee a nouveau")
    @WithMockUser(roles = "GESTIONNAIRE")
    void validationCommandeDejaValideeRefusee() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(post("/commandes/{id}/valider", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageErreur",
                        containsString("en attente")));

        assertThat(commandeRechargee(commande.getId()).getStatut())
                .isEqualTo(StatutCommande.VALIDEE);
    }

    @Test
    @DisplayName("US-20 : un visiteur anonyme ne peut pas valider une commande")
    void validationAnonymeRedirige() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/valider", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(commandeRechargee(commande.getId()).getStatut())
                .isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("US-20 : un POST de validation sans jeton CSRF est rejete")
    @WithMockUser(roles = "GESTIONNAIRE")
    void csrfRequisValidation() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/valider", commande.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .redirectedUrl("/login?expiree"));

        assertThat(commandeRechargee(commande.getId()).getStatut())
                .isEqualTo(StatutCommande.EN_ATTENTE);
    }

    @Test
    @DisplayName("US-21 : receptionner une commande validee met a jour le statut et les stocks")
    @WithMockUser(username = "gestionnaire", roles = "GESTIONNAIRE")
    void receptionCommandeValidee() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);
        int stockClavier = produits.findById(clavierId).orElseThrow().getStockActuel();
        int stockSouris = produits.findById(sourisId).orElseThrow().getStockActuel();

        mvc.perform(post("/commandes/{id}/receptionner", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageSucces",
                        containsString("receptionnee avec succes")));

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(produits.findById(clavierId).orElseThrow().getStockActuel()).isEqualTo(stockClavier + 1);
        assertThat(produits.findById(sourisId).orElseThrow().getStockActuel()).isEqualTo(stockSouris + 1);
        assertThat(mouvementsStock.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("US-21 : une commande non validee ne peut pas etre receptionnee")
    @WithMockUser(roles = "GESTIONNAIRE")
    void receptionCommandeNonValideeRefusee() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(post("/commandes/{id}/receptionner", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("/commandes/*"))
                .andExpect(flash().attribute("messageErreur", containsString("validee")));

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
        assertThat(mouvementsStock.count()).isZero();
    }

    @Test
    @DisplayName("US-21 : une commande livree ne peut pas etre receptionnee une seconde fois")
    @WithMockUser(username = "gestionnaire", roles = "GESTIONNAIRE")
    void receptionCommandeLivreeRefusee() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(post("/commandes/{id}/receptionner", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/commandes/{id}/receptionner", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("messageErreur", containsString("validee")));

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(mouvementsStock.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("US-21 : le detail d'une commande validee propose la reception")
    @WithMockUser(roles = "GESTIONNAIRE")
    void detailCommandeValideeAfficheReception() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(get("/commandes/{id}", commande.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/commandes/" + commande.getId() + "/receptionner")))
                .andExpect(content().string(containsString("Réceptionner la commande")));
    }

    @Test
    @DisplayName("US-21 : un visiteur anonyme ne peut pas receptionner une commande")
    void receptionAnonymeRedirige() throws Exception {
        Commande commande = commande(StatutCommande.VALIDEE);

        mvc.perform(post("/commandes/{id}/receptionner", commande.getId()).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(commandeRechargee(commande.getId()).getStatut()).isEqualTo(StatutCommande.VALIDEE);
        assertThat(mouvementsStock.count()).isZero();
    }

    @Test
    @DisplayName("US-20 : la liste applique les filtres de statut, fournisseur et dates")
    @WithMockUser(roles = "GESTIONNAIRE")
    void filtrageDeLaListe() throws Exception {
        commande(StatutCommande.EN_ATTENTE);
        Commande validee = commande(StatutCommande.VALIDEE);

        MvcResult resultat = mvc.perform(get("/commandes")
                        .param("statut", "VALIDEE")
                        .param("fournisseurId", atlasId.toString())
                        .param("debut", LocalDate.now().toString())
                        .param("fin", LocalDate.now().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("commandes/liste"))
                .andReturn();

        @SuppressWarnings("unchecked")
        List<Commande> visibles = (List<Commande>) resultat.getModelAndView().getModel().get("commandes");
        assertThat(visibles).extracting(Commande::getId).containsExactly(validee.getId());
    }

    @Test
    @DisplayName("L'export des commandes porte le BOM, les en-tetes et aucun secret")
    @WithMockUser(roles = "GESTIONNAIRE")
    void exportDesCommandes() throws Exception {
        commandeEnAttente();

        MvcResult resultat = mvc.perform(get("/commandes/export.csv"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.matchesPattern(
                                "attachment; filename=\"stockflow_commandes_\\d{8}_\\d{4}\\.csv\"")))
                .andReturn();

        byte[] octets = resultat.getResponse().getContentAsByteArray();
        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
        String csv = new String(octets, StandardCharsets.UTF_8);
        assertThat(csv).contains("Numéro;Date;Fournisseur;Statut;Nombre de lignes;Montant total;Créée par");
        assertThat(csv).contains("CMD-TEST-");
        assertThat(csv.toLowerCase()).doesNotContain("password").doesNotContain("mot de passe");
        assertThat(csv).doesNotContain("$2a$").doesNotContain("$2b$").doesNotContain("$2y$");
    }

    @Test
    @DisplayName("L'export du detail d'une commande resume ses lignes sans donnees d'authentification")
    @WithMockUser(roles = "GESTIONNAIRE")
    void exportDuDetail() throws Exception {
        Commande commande = commandeEnAttente();

        MvcResult resultat = mvc.perform(get("/commandes/{id}/export.csv", commande.getId()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.matchesPattern(
                                "attachment; filename=\"stockflow_commande_[^\"]+\\.csv\"")))
                .andReturn();

        byte[] octets = resultat.getResponse().getContentAsByteArray();
        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
        String csv = new String(octets, StandardCharsets.UTF_8);
        assertThat(csv).contains("Référence produit;Nom;Quantité commandée;Prix unitaire;Sous-total");
        assertThat(csv).contains("REF-001;Clavier mecanique;1;349,90;349,90");
        assertThat(csv.toLowerCase()).doesNotContain("password").doesNotContain("mot de passe");
    }

    @Test
    @DisplayName("Un visiteur anonyme ne peut ni consulter le detail ni exporter les commandes")
    void exportsEtDetailAnonymesRediriges() throws Exception {
        Commande commande = commandeEnAttente();

        mvc.perform(get("/commandes/{id}", commande.getId())).andExpect(status().is3xxRedirection());
        mvc.perform(get("/commandes/export.csv")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/commandes/{id}/export.csv", commande.getId()))
                .andExpect(status().is3xxRedirection());
    }

    private Commande commandeRechargee(Long id) {
        return commandes.findById(id).orElseThrow();
    }
}
