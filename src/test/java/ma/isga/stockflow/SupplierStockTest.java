package ma.isga.stockflow;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ma.isga.stockflow.model.*;
import ma.isga.stockflow.repository.*;
import ma.isga.stockflow.service.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SupplierStockTest {
    @Autowired FournisseurRepository fournisseurs;
    @Autowired ProduitRepository produits;
    @Autowired CommandeRepository commandes;
    @Autowired MouvementRepository mouvements;
    @Autowired FournisseurService service;
    @Autowired StockService stock;
    @Autowired MockMvc mvc;

    private Fournisseur fournisseur() {
        Fournisseur f = new Fournisseur();
        f.setNom("Acme");
        f.setEmail("a@acme.ma");
        return fournisseurs.save(f);
    }

    private Produit produit() {
        Produit p = new Produit();
        p.setNom("Article");
        p.setFournisseur(fournisseur());
        p.setStock(10);
        return produits.save(p);
    }

    @Test
    void archivageProtegeEtHistoriqueConserve() {
        Fournisseur f = fournisseur();
        Commande c = new Commande();
        c.setFournisseur(f);
        c.setReference("CMD-1");
        commandes.save(c);
        assertThatThrownBy(() -> service.archiver(f.getId())).isInstanceOf(MetierException.class);
        assertThat(f.isArchive()).isFalse();
        c.setStatut(StatutCommande.VALIDEE);
        assertThatThrownBy(() -> service.archiver(f.getId())).isInstanceOf(MetierException.class);
        c.setStatut(StatutCommande.RECEPTIONNEE);
        service.archiver(f.getId());
        assertThat(f.isArchive()).isTrue();
        assertThat(commandes.findByFournisseurId(f.getId())).hasSize(1);
    }

    @Test
    void entreeEtAjustementTraces() {
        Produit p = produit();
        stock.enregistrer(p.getId(), 5, "ENTREE", "Livraison", "anass");
        assertThat(p.getStock()).isEqualTo(15);
        stock.enregistrer(p.getId(), 7, "AJUSTEMENT", "Inventaire", "anass");
        assertThat(p.getStock()).isEqualTo(7);
        assertThat(mouvements.findAll())
                .hasSize(2)
                .allSatisfy(
                        m -> {
                            assertThat(m.getUtilisateur()).isEqualTo("anass");
                            assertThat(m.getDate()).isNotNull();
                        });
        assertThat(mouvements.findAll().get(1).getQuantite()).isEqualTo(-8);
    }

    @Test
    void quantitesEtMotifInvalidesSansMutation() {
        Produit p = produit();
        assertThatThrownBy(() -> stock.enregistrer(p.getId(), 0, "ENTREE", "", "anass"))
                .isInstanceOf(MetierException.class);
        assertThatThrownBy(
                        () -> stock.enregistrer(p.getId(), -1, "AJUSTEMENT", "Inventaire", "anass"))
                .isInstanceOf(MetierException.class);
        assertThatThrownBy(() -> stock.enregistrer(p.getId(), 5, "AJUSTEMENT", " ", "anass"))
                .isInstanceOf(MetierException.class);
        assertThatThrownBy(
                        () -> stock.enregistrer(p.getId(), Long.MAX_VALUE, "ENTREE", "", "anass"))
                .isInstanceOf(MetierException.class);
        assertThat(p.getStock()).isEqualTo(10);
        assertThat(mouvements.count()).isZero();
    }

    @Test
    @WithMockUser(roles = "GESTIONNAIRE")
    void pagesEtModification() throws Exception {
        Produit p = produit();
        Long id = p.getFournisseur().getId();
        mvc.perform(get("/fournisseurs").param("recherche", "acm").param("ordre", "desc"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Acme")));
        mvc.perform(get("/fournisseurs/" + id))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Article")));
        mvc.perform(get("/fournisseurs/" + id + "/modifier")).andExpect(status().isOk());
        mvc.perform(
                        post("/fournisseurs/" + id + "/modifier")
                                .with(csrf())
                                .param("nom", "Renomme")
                                .param("email", "b@acme.ma"))
                .andExpect(status().is3xxRedirection());
        assertThat(service.obtenir(id).getNom()).isEqualTo("Renomme");
        mvc.perform(get("/stock")).andExpect(status().isOk());
        mvc.perform(
                        post("/stock")
                                .with(csrf())
                                .param("produitId", p.getId().toString())
                                .param("quantite", "2")
                                .param("type", "ENTREE"))
                .andExpect(flash().attributeExists("messageSucces"));
        assertThat(p.getStock()).isEqualTo(12);
    }

    @Test
    @WithMockUser(roles = "AUTRE")
    void roleRefuse() throws Exception {
        mvc.perform(get("/stock")).andExpect(status().isForbidden());
    }
}
