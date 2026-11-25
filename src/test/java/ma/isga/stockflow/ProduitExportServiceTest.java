package ma.isga.stockflow;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.ProduitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests de l'export CSV des produits (SAD-38) : structure du fichier,
 * echappement, securite et reutilisation des filtres de la liste.
 */
@Tag("integration")
@SpringBootTest
@Transactional
class ProduitExportServiceTest {

    private static final String EN_TETE =
            "Reference;Nom;Fournisseur;Prix;Stock actuel;Seuil;Sous le seuil;Statut";

    @Autowired private ProduitService service;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;

    private Fournisseur atlas;
    private Fournisseur nova;

    @BeforeEach
    void initialiser() {
        produits.deleteAll();
        fournisseurs.deleteAll();

        atlas = fournisseur("Atlas Fournitures");
        nova = fournisseur("Nova Distribution");

        creer("REF-001", "Clavier mecanique", "349.90", 42, 10, atlas);
        creer("REF-002", "Souris optique", "99.00", 5, 10, atlas);   // sous seuil
        creer("REF-003", "Ecran 27 pouces", "1899.00", 12, 5, nova);
        creer("REF-004", "Casque audio", "249.50", 3, 3, nova);      // sous seuil (egal)
    }

    private Fournisseur fournisseur(String nom) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setEmail(nom.toLowerCase().replace(" ", ".") + "@stockflow.ma");
        return fournisseurs.save(f);
    }

    private Produit creer(String reference, String nom, String prix,
                          int stock, int seuil, Fournisseur fournisseur) {
        return produits.save(new Produit(
                reference, nom, new BigDecimal(prix), stock, seuil, fournisseur));
    }

    private String csv() {
        return service.genererCsv(service.listerPourExport("", false, "nom", true));
    }

    // ---------- Structure ----------

    @Test
    @DisplayName("Le CSV commence par le BOM UTF-8 puis par la ligne d'en-tetes")
    void bomEtEnTete() {
        assertThat(csv()).startsWith("\uFEFF" + EN_TETE + "\r\n");
    }

    @Test
    @DisplayName("Le prix utilise la virgule decimale et deux decimales, les booleens Oui/Non")
    void formatDesValeurs() {
        String csv = csv();

        assertThat(csv).contains("REF-001;Clavier mecanique;Atlas Fournitures;349,90;42;10;Non;Actif\r\n");
        assertThat(csv).contains("REF-002;Souris optique;Atlas Fournitures;99,00;5;10;Oui;Actif\r\n");
    }

    @Test
    @DisplayName("Une liste vide produit uniquement le BOM et l'en-tete")
    void listeVide() {
        String csv = service.genererCsv(List.of());

        assertThat(csv).isEqualTo("\uFEFF" + EN_TETE + "\r\n");
        assertThat(csv.lines().count()).isEqualTo(1);
    }

    // ---------- Echappement et securite ----------

    @Test
    @DisplayName("Les points-virgules, guillemets et retours a la ligne sont echappes")
    void echappement() {
        Produit p = new Produit("REF-100", "Vis \"spéciale\"; 3mm\n2e ligne",
                new BigDecimal("12.5"), 2, 1, atlas);

        String csv = service.genererCsv(List.of(p));

        assertThat(csv).contains("\"Vis \"\"spéciale\"\"; 3mm\n2e ligne\"");
        // Une valeur piegee ne peut pas creer de colonne supplementaire.
        assertThat(csv.lines().filter(l -> l.contains("REF-100")).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Un nom de produit commencant par = + - @ ne devient pas une formule Excel")
    void protectionInjectionFormules() {
        for (String debut : List.of("=", "+", "-", "@")) {
            Produit p = new Produit("REF-" + debut, debut + "SUM(1)",
                    BigDecimal.ONE, 1, 0, atlas);

            assertThat(service.genererCsv(List.of(p))).contains("'" + debut + "SUM(1)");
        }
    }

    // ---------- Filtres (memes regles que la liste) ----------

    @Test
    @DisplayName("Le filtre de recherche est applique a l'export")
    void filtreRecherche() {
        List<Produit> resultat = service.listerPourExport("nova", false, "nom", true);

        assertThat(resultat).extracting(Produit::getReference)
                .containsExactlyInAnyOrder("REF-003", "REF-004");
        String csv = service.genererCsv(resultat);
        assertThat(csv).contains("Ecran 27 pouces", "Casque audio")
                .doesNotContain("Clavier mecanique", "Souris optique");
    }

    @Test
    @DisplayName("Le filtre actifs / archives est applique a l'export")
    void filtreArchives() {
        service.archiver(produits.findAll().stream()
                .filter(p -> "REF-001".equals(p.getReference()))
                .findFirst().orElseThrow().getId());

        String actifs = service.genererCsv(service.listerPourExport("", false, "nom", true));
        String archives = service.genererCsv(service.listerPourExport("", true, "nom", true));

        assertThat(actifs).doesNotContain("REF-001").contains("REF-004");
        assertThat(archives).contains("REF-001;Clavier mecanique;Atlas Fournitures;349,90;42;10;Non;Archive")
                .doesNotContain("REF-004");
    }

    @Test
    @DisplayName("Le tri et son sens sont appliques, avec la meme whitelist que la liste")
    void triEtSens() {
        List<Produit> decroissant = service.listerPourExport("", false, "prix", false);
        assertThat(decroissant.get(0).getReference()).isEqualTo("REF-003");
        assertThat(decroissant.get(3).getReference()).isEqualTo("REF-002");

        List<Produit> parFournisseur = service.listerPourExport("", false, "fournisseur.nom", true);
        assertThat(parFournisseur).hasSize(4);
        assertThat(parFournisseur.get(0).getFournisseur().getNom()).isEqualTo("Atlas Fournitures");
        assertThat(parFournisseur.get(3).getFournisseur().getNom()).isEqualTo("Nova Distribution");

        List<Produit> parDefaut = service.listerPourExport("", false, "colonne_inexistante", true);
        assertThat(parDefaut.get(0).getNom()).isEqualTo("Casque audio");
    }
}
