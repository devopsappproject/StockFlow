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
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.CommandeService;
import ma.isga.stockflow.service.MetierException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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

@SpringBootTest
@Transactional
class CommandeServiceTest {

    @Autowired private CommandeService service;
    @Autowired private CommandeRepository commandes;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private ProduitRepository produits;

    private Fournisseur atlas;
    private Fournisseur nova;
    private Produit clavier;
    private Produit souris;
    private Produit ecran;
    private Produit casqueArchive;

    @BeforeEach
    void initialiser() {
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
        LigneCommandeForm l = new LigneCommandeForm();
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
}
