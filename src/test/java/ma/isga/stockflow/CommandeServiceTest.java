package ma.isga.stockflow;

import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.dto.ProduitOption;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.CommandeService;
import ma.isga.stockflow.service.MetierException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@SpringBootTest
@Transactional
class CommandeServiceTest {

    @Autowired private CommandeService service;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;
    @Autowired private MouvementStockRepository mouvementsStock;

    private Fournisseur atlas;
    private Fournisseur nova;
    private Produit clavier;
    private Produit souris;
    private Produit ecran;
    private Produit casqueArchive;

    @BeforeEach
    void initialiser() {
        mouvementsStock.deleteAll();
        commandes.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        atlas = fournisseur("Atlas Fournitures");
        nova = fournisseur("Nova Distribution");
        clavier = produit("REF-001", "Clavier mecanique", "349.90", atlas);
        souris = produit("REF-002", "Souris optique", "99.00", atlas);
        ecran = produit("REF-003", "Ecran 27 pouces", "1899.00", nova);
        casqueArchive = produit("REF-004", "Casque audio", "249.50", atlas);
        casqueArchive.setArchive(true);
        produits.save(casqueArchive);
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

    private LigneCommandeForm ligne(Long produitId, int quantite, String prix) {
        return ligneModifiable(null, produitId, quantite, prix);
    }

    private LigneCommandeForm ligneModifiable(Long ligneId, Long produitId,
                                              int quantite, String prix) {
        LigneCommandeForm l = new LigneCommandeForm();
        l.setId(ligneId);
        l.setProduitId(produitId);
        l.setQuantite(quantite);
        l.setPrixUnitaire(new BigDecimal(prix));
        return l;
    }

    private CommandeForm formulaire(Long fournisseurId, LigneCommandeForm... lignes) {
        CommandeForm f = new CommandeForm();
        f.setFournisseurId(fournisseurId);
        f.setLignes(new ArrayList<>(List.of(lignes)));
        return f;
    }

    @Test
    @DisplayName("US-18 : une commande est creee en attente avec un montant calcule automaticement")
    void creationAvecPlusieursLignes() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 2, "349.90"),
                ligne(souris.getId(), 3, "99.00")));

        assertThat(cree.getId()).isNotNull();
        assertThat(cree.getNumero()).startsWith("CMD-" + LocalDate.now().getYear() + "-");
        assertThat(cree.getFournisseur()).isEqualTo(atlas);
        assertThat(cree.getDateCommande()).isEqualTo(LocalDate.now());
        assertThat(cree.getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
        assertThat(cree.getMontant()).isEqualByComparingTo("996.80");
        assertThat(cree.getLignes()).hasSize(2);
        assertThat(cree.getLignes())
                .extracting(l -> l.getProduit().getReference())
                .containsExactly("REF-001", "REF-002");
        assertThat(cree.getLignes().get(0).getDesignation()).isEqualTo("Clavier mecanique");
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("996.80");
    }

    private Commande commandeRechargee(Long id) {
        return commandes.findById(id).orElseThrow();
    }

    @Test
    @DisplayName("US-18 : deux commandes successives ont des numeros differents")
    void numerosUniques() {
        Commande premiere = service.creer(formulaire(atlas.getId(), ligne(clavier.getId(), 1, "349.90")));
        Commande seconde = service.creer(formulaire(nova.getId(), ligne(ecran.getId(), 1, "1899.00")));

        assertThat(premiere.getNumero()).isNotEqualTo(seconde.getNumero());
    }

    @Test
    @DisplayName("US-18 : une commande sans ligne est refusee")
    void auMoinsUneLigne() {
        assertThatThrownBy(() -> service.creer(formulaire(atlas.getId())))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("Au moins une ligne");
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : les lignes entierement vides sont ignorees")
    void lignesVidesIgnorees() {
        LigneCommandeForm vide = new LigneCommandeForm();
        Commande cree = service.creer(formulaire(atlas.getId(),
                vide, ligne(clavier.getId(), 1, "349.90")));

        assertThat(cree.getLignes()).hasSize(1);
        assertThat(cree.getMontant()).isEqualByComparingTo("349.90");
    }

    @Test
    @DisplayName("US-18 : un produit d'un autre fournisseur n'est pas proposable")
    void produitAutreFournisseurRefuse() {
        assertThatThrownBy(() -> service.creer(formulaire(atlas.getId(),
                ligne(ecran.getId(), 1, "1899.00"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : un produit archive n'est pas proposable")
    void produitArchiveRefuse() {
        assertThatThrownBy(() -> service.creer(formulaire(atlas.getId(),
                ligne(casqueArchive.getId(), 1, "249.50"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : un fournisseur archive ne peut pas recevoir de commande")
    void fournisseurArchiveRefuse() {
        nova.setArchive(true);
        fournisseurs.save(nova);

        assertThatThrownBy(() -> service.creer(formulaire(nova.getId(),
                ligne(ecran.getId(), 1, "1899.00"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("archive");
        assertThat(commandes.count()).isZero();
    }

    @Test
    @DisplayName("US-18 : seuls les produits actifs du fournisseur sont proposables")
    void produitsProposables() {
        assertThat(service.produitsProposables(atlas.getId()))
                .extracting(ProduitOption::getReference)
                .containsExactly("REF-001", "REF-002");
        assertThat(service.produitsProposables(nova.getId()))
                .extracting(ProduitOption::getReference)
                .containsExactly("REF-003");
        assertThat(service.produitsProposables(null)).isEmpty();
    }

    @Test
    @DisplayName("US-19 : modifier les quantites recalcule le montant et conserve les lignes")
    void modificationRecalculeMontant() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 2, "349.90"),
                ligne(souris.getId(), 3, "99.00")));
        Long idClavier = cree.getLignes().get(0).getId();
        Long idSouris = cree.getLignes().get(1).getId();

        Commande modifiee = service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(idClavier, clavier.getId(), 4, "349.90"),
                ligneModifiable(idSouris, souris.getId(), 1, "99.00")));

        assertThat(modifiee.getLignes()).hasSize(2);
        assertThat(modifiee.getLignes())
                .extracting(l -> l.getId())
                .containsExactly(idClavier, idSouris);
        assertThat(modifiee.getLignes().get(0).getQuantite()).isEqualTo(4);
        assertThat(modifiee.getLignes().get(1).getQuantite()).isEqualTo(1);
        assertThat(modifiee.getMontant()).isEqualByComparingTo("1498.60");
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("1498.60");
    }

    @Test
    @DisplayName("US-19 : ajouter puis retirer une ligne recalcule le montant a chaque fois")
    void modificationAjouteEtSupprimeLigne() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        Long idClavier = cree.getLignes().get(0).getId();
        Produit imprimante = produit("REF-005", "Imprimante", "799.00", atlas);

        Commande avecAjout = service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(idClavier, clavier.getId(), 2, "349.90"),
                ligne(imprimante.getId(), 1, "799.00")));

        assertThat(avecAjout.getLignes()).hasSize(2);
        assertThat(avecAjout.getMontant()).isEqualByComparingTo("1498.80");
        Long idImprimante = avecAjout.getLignes().get(1).getId();
        assertThat(idImprimante).isNotNull();

        Commande apresSuppression = service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(idClavier, clavier.getId(), 2, "349.90")));

        assertThat(apresSuppression.getLignes()).hasSize(1);
        assertThat(apresSuppression.getLignes().get(0).getId()).isEqualTo(idClavier);
        assertThat(apresSuppression.getMontant()).isEqualByComparingTo("699.80");
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("699.80");
    }

    @Test
    @DisplayName("US-19 : une commande non en attente n'est pas modifiable")
    void commandeNonEnAttenteNonModifiable() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        cree.setStatut(StatutCommande.VALIDEE);
        commandes.saveAndFlush(cree);

        assertThatThrownBy(() -> service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(cree.getLignes().get(0).getId(), clavier.getId(), 5, "349.90"))))
                .isInstanceOf(MetierException.class)
                .hasMessage(CommandeService.MESSAGE_NON_MODIFIABLE);
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("349.90");
    }

    @Test
    @DisplayName("US-19 : un produit etranger ou archive ne peut pas etre ajoute")
    void modificationProduitNonProposableRefusee() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        Long idClavier = cree.getLignes().get(0).getId();

        assertThatThrownBy(() -> service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(idClavier, ecran.getId(), 1, "1899.00"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");
        assertThatThrownBy(() -> service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(idClavier, casqueArchive.getId(), 1, "249.50"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("n'est pas proposable");
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("349.90");
    }

    @Test
    @DisplayName("US-19 : un identifiant de ligne appartenant a une autre commande est refuse")
    void modificationLigneEtrangereRefusee() {
        Commande premiere = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        Commande seconde = service.creer(formulaire(atlas.getId(),
                ligne(souris.getId(), 1, "99.00")));
        Long idLigneEtrangere = seconde.getLignes().get(0).getId();

        assertThatThrownBy(() -> service.modifier(premiere.getId(), formulaire(atlas.getId(),
                ligneModifiable(idLigneEtrangere, clavier.getId(), 2, "349.90"))))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("Ligne de commande invalide");
    }

    @Test
    @DisplayName("US-19 : une modification sans ligne est refusee")
    void modificationSansLigneRefusee() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));

        assertThatThrownBy(() -> service.modifier(cree.getId(), formulaire(atlas.getId())))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("Au moins une ligne");
    }

    @Test
    @DisplayName("US-19 : un produit deja commande reste proposable meme s'il est archive")
    void produitArchiveDejaCommandeToujoursProposable() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        clavier.setArchive(true);
        produits.save(clavier);

        assertThat(service.produitsModifiables(commandeRechargee(cree.getId())))
                .extracting(ProduitOption::getReference)
                .containsExactly("REF-001", "REF-002");

        Commande modifiee = service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(cree.getLignes().get(0).getId(), clavier.getId(), 3, "349.90")));
        assertThat(modifiee.getMontant()).isEqualByComparingTo("1049.70");
    }

    @Test
    @DisplayName("US-20 : valider une commande en attente passe son statut a VALIDEE")
    void validationCommandeEnAttente() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));

        Commande validee = service.valider(cree.getId());

        assertThat(validee.getStatut()).isEqualTo(StatutCommande.VALIDEE);
        assertThat(commandeRechargee(cree.getId()).getStatut()).isEqualTo(StatutCommande.VALIDEE);
    }

    @Test
    @DisplayName("US-20 : une commande validee n'est plus modifiable")
    void commandeValideeNonModifiable() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        service.valider(cree.getId());

        assertThatThrownBy(() -> service.modifier(cree.getId(), formulaire(atlas.getId(),
                ligneModifiable(cree.getLignes().get(0).getId(), clavier.getId(), 5, "349.90"))))
                .isInstanceOf(MetierException.class)
                .hasMessage(CommandeService.MESSAGE_NON_MODIFIABLE);
        assertThatThrownBy(() -> service.valider(cree.getId()))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("en attente");
        assertThat(commandeRechargee(cree.getId()).getStatut()).isEqualTo(StatutCommande.VALIDEE);
        assertThat(commandeRechargee(cree.getId()).getMontant()).isEqualByComparingTo("349.90");
    }

    @Test
    @DisplayName("US-21 : receptionner une commande validee la passe a LIVREE et genere une entree par ligne")
    void receptionCommandeValidee() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 2, "349.90"),
                ligne(souris.getId(), 3, "99.00")));
        service.valider(cree.getId());
        int stockClavier = clavier.getStockActuel();
        int stockSouris = souris.getStockActuel();

        Commande livree = service.receptionner(cree.getId(), "gestionnaire");

        assertThat(livree.getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(commandeRechargee(cree.getId()).getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(produits.findById(clavier.getId()).orElseThrow().getStockActuel()).isEqualTo(stockClavier + 2);
        assertThat(produits.findById(souris.getId()).orElseThrow().getStockActuel()).isEqualTo(stockSouris + 3);
        assertThat(mouvementsStock.findAll())
                .hasSize(2)
                .allSatisfy(m -> {
                    assertThat(m.getType()).isEqualTo("ENTREE");
                    assertThat(m.getUtilisateur()).isEqualTo("gestionnaire");
                    assertThat(m.getMotif()).contains("Reception commande " + cree.getNumero());
                })
                .extracting(m -> m.getProduit().getId(), ma.isga.stockflow.model.MouvementStock::getQuantite)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(clavier.getId(), 2),
                        org.assertj.core.groups.Tuple.tuple(souris.getId(), 3));
    }

    @Test
    @DisplayName("US-21 : une commande ne peut etre receptionnee qu'une seule fois")
    void receptionUnique() {
        Commande cree = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));
        service.valider(cree.getId());
        int stockInitial = clavier.getStockActuel();
        service.receptionner(cree.getId(), "gestionnaire");

        assertThatThrownBy(() -> service.receptionner(cree.getId(), "gestionnaire"))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("validee");
        assertThat(commandeRechargee(cree.getId()).getStatut()).isEqualTo(StatutCommande.LIVREE);
        assertThat(produits.findById(clavier.getId()).orElseThrow().getStockActuel())
                .isEqualTo(stockInitial + 1);
        assertThat(mouvementsStock.findAll()).hasSize(1);
    }

    @Test
    @DisplayName("US-21 : seule une commande validee peut etre receptionnee")
    void receptionSeuleCommandeValidee() {
        Commande enAttente = service.creer(formulaire(atlas.getId(),
                ligne(clavier.getId(), 1, "349.90")));

        assertThatThrownBy(() -> service.receptionner(enAttente.getId(), "gestionnaire"))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("validee");
        assertThat(commandeRechargee(enAttente.getId()).getStatut()).isEqualTo(StatutCommande.EN_ATTENTE);
        assertThat(produits.findById(clavier.getId()).orElseThrow().getStockActuel())
                .isEqualTo(clavier.getStockActuel());
        assertThat(mouvementsStock.findAll()).isEmpty();
    }
}
