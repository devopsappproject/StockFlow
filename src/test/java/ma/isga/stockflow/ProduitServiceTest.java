package ma.isga.stockflow;

import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.ProduitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests des regles de consultation des produits : recherche (nom / reference /
 * fournisseur), pagination, tri et detection du seuil.
 */
@Tag("integration")
@SpringBootTest
@Transactional
class ProduitServiceTest {

    @Autowired private ProduitService service;
    @Autowired private ProduitRepository produits;
    @Autowired private FournisseurRepository fournisseurs;
    @Autowired private MouvementStockRepository mouvements;

    private Fournisseur atlas;
    private Fournisseur nova;
    private Produit clavier;

    @BeforeEach
    void initialiser() {
        // Les mouvements referencent les produits : ils sont supprimes d'abord.
        mouvements.deleteAll();
        produits.deleteAll();
        fournisseurs.deleteAll();

        atlas = fournisseur("Atlas Fournitures");
        nova = fournisseur("Nova Distribution");

        clavier = creer("REF-001", "Clavier mecanique", "349.90", 42, 10, atlas);
        creer("REF-002", "Souris optique", "99.00", 5, 10, atlas);      // sous seuil
        creer("REF-003", "Ecran 27 pouces", "1899.00", 12, 5, nova);
        creer("REF-004", "Casque audio", "249.50", 3, 3, nova);         // sous seuil (egal)
    }

    private Fournisseur fournisseur(String nom) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setEmail(nom.toLowerCase().replace(" ", ".") + "@stockflow.ma");
        return fournisseurs.save(f);
    }

    private Produit creer(String reference, String nom, String prix,
                          int stock, int seuil, Fournisseur fournisseur) {
        Produit p = new Produit(reference, nom, new BigDecimal(prix), stock, seuil, fournisseur);
        return produits.save(p);
    }

    private ProduitForm formulaire(String reference, Long fournisseurId) {
        ProduitForm f = new ProduitForm();
        f.setReference(reference);
        f.setNom("Nouveau produit");
        f.setPrix(new BigDecimal("129.00"));
        f.setStockActuel(5);
        f.setSeuil(2);
        f.setFournisseurId(fournisseurId);
        return f;
    }

    /** Formulaire de modification correctement prepare, avec des valeurs differentes. */
    private ProduitForm formulaireModification(Long fournisseurId) {
        ProduitForm f = ProduitForm.depuis(clavier);
        f.setNom("Clavier mecanique RGB");
        f.setDescription("Nouvelle description");
        f.setPrix(new BigDecimal("399.90"));
        f.setSeuil(15);
        f.setFournisseurId(fournisseurId);
        return f;
    }

    // ---------- Recherche ----------

    @Test
    @DisplayName("Recherche par nom, insensible a la casse")
    void rechercheParNom() {
        Page<Produit> page = service.rechercher("CLAVIER", 0, 20, "nom", "asc");

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getReference()).isEqualTo("REF-001");
    }

    @Test
    @DisplayName("Recherche par reference")
    void rechercheParReference() {
        Page<Produit> page = service.rechercher("REF-003", 0, 20, "nom", "asc");

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getNom()).isEqualTo("Ecran 27 pouces");
    }

    @Test
    @DisplayName("Recherche par fournisseur")
    void rechercheParFournisseur() {
        Page<Produit> page = service.rechercher("nova", 0, 20, "nom", "asc");

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent())
                .extracting(Produit::getReference)
                .containsExactlyInAnyOrder("REF-003", "REF-004");
    }

    @Test
    @DisplayName("Une recherche vide renvoie tous les produits")
    void rechercheVideRenvoieTout() {
        assertThat(service.rechercher(null, 0, 20, "nom", "asc").getTotalElements()).isEqualTo(4);
        assertThat(service.rechercher("   ", 0, 20, "nom", "asc").getTotalElements()).isEqualTo(4);
    }

    @Test
    @DisplayName("Une recherche sans resultat renvoie une page vide")
    void rechercheSansResultat() {
        Page<Produit> page = service.rechercher("inexistant-xyz", 0, 20, "nom", "asc");

        assertThat(page.getTotalElements()).isZero();
        assertThat(page.getContent()).isEmpty();
    }

    // ---------- Pagination & tri ----------

    @Test
    @DisplayName("La pagination decoupe les resultats et expose le nombre de pages")
    void pagination() {
        Page<Produit> premiere = service.rechercher("", 0, 2, "nom", "asc");
        assertThat(premiere.getContent()).hasSize(2);
        assertThat(premiere.getTotalElements()).isEqualTo(4);
        assertThat(premiere.getTotalPages()).isEqualTo(2);

        Page<Produit> seconde = service.rechercher("", 1, 2, "nom", "asc");
        assertThat(seconde.getNumber()).isEqualTo(1);
        assertThat(seconde.getContent()).hasSize(2);
    }

    @Test
    @DisplayName("Le tri par prix descendant place le produit le plus cher en tete")
    void triParPrixDescendant() {
        Page<Produit> page = service.rechercher("", 0, 20, "prix", "desc");

        assertThat(page.getContent().get(0).getReference()).isEqualTo("REF-003");
        assertThat(page.getContent().get(3).getReference()).isEqualTo("REF-002");
    }

    @Test
    @DisplayName("Le tri par nom ascendant est respecte")
    void triParNomAscendant() {
        Page<Produit> page = service.rechercher("", 0, 20, "nom", "asc");

        assertThat(page.getContent().get(0).getNom()).isEqualTo("Casque audio");
    }

    @Test
    @DisplayName("Le tri par fournisseur est autorise")
    void triParFournisseur() {
        Page<Produit> page = service.rechercher("", 0, 20, "fournisseur.nom", "asc");

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent().get(0).getFournisseur().getNom()).isEqualTo("Atlas Fournitures");
    }

    @Test
    @DisplayName("Une colonne de tri inconnue retombe sur le tri par defaut (whitelist)")
    void triInconnuIgnore() {
        Page<Produit> page = service.rechercher("", 0, 20, "colonne_inexistante", "asc");

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent().get(0).getNom()).isEqualTo("Casque audio");
    }

    // ---------- Seuil ----------

    @Test
    @DisplayName("Les produits a stock inferieur ou egal au seuil sont signales")
    void detectionSousSeuil() {
        Page<Produit> page = service.rechercher("", 0, 20, "reference", "asc");

        assertThat(page.getContent())
                .filteredOn(Produit::estSousSeuil)
                .extracting(Produit::getReference)
                .containsExactly("REF-002", "REF-004");

        assertThat(page.getContent().get(0).estSousSeuil()).isFalse(); // REF-001
    }

    // ---------- Creation (US-06) ----------

    @Test
    @DisplayName("La creation enregistre un produit avec ses informations")
    void creationProduit() {
        ProduitForm f = formulaire("REF-100", atlas.getId());
        f.setDescription("Description du produit");

        Produit cree = service.creer(f);

        assertThat(cree.getId()).isNotNull();
        assertThat(cree.getReference()).isEqualTo("REF-100");
        assertThat(cree.getNom()).isEqualTo("Nouveau produit");
        assertThat(cree.getDescription()).isEqualTo("Description du produit");
        assertThat(cree.getPrix()).isEqualByComparingTo("129.00");
        assertThat(cree.getStockActuel()).isEqualTo(5);
        assertThat(cree.getSeuil()).isEqualTo(2);
        assertThat(cree.getFournisseur()).isEqualTo(atlas);
        assertThat(cree.isArchive()).isFalse();
        assertThat(produits.findById(cree.getId())).isPresent();
    }

    @Test
    @DisplayName("Une reference deja utilisee est refusee, meme avec une autre casse")
    void referenceDupliquee() {
        ProduitForm f = formulaire("ref-001", atlas.getId());

        assertThatThrownBy(() -> service.creer(f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("existe deja");
        assertThat(produits.count()).isEqualTo(4);
    }

    @Test
    @DisplayName("Un fournisseur archive ne peut pas etre utilise")
    void fournisseurArchiveRefuse() {
        Fournisseur ancien = fournisseur("Ancien Fournisseur");
        ancien.setArchive(true);
        fournisseurs.save(ancien);
        ProduitForm f = formulaire("REF-200", ancien.getId());

        assertThatThrownBy(() -> service.creer(f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("archive");
        assertThat(produits.count()).isEqualTo(4);
    }

    @Test
    @DisplayName("Un fournisseur introuvable est refuse")
    void fournisseurIntrouvableRefuse() {
        ProduitForm f = formulaire("REF-201", 999_999L);

        assertThatThrownBy(() -> service.creer(f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("Fournisseur introuvable");
        assertThat(produits.count()).isEqualTo(4);
    }

    @Test
    @DisplayName("Seuls les fournisseurs actifs sont proposes, tries par nom")
    void fournisseursActifs() {
        Fournisseur ancien = fournisseur("Ancien Fournisseur");
        ancien.setArchive(true);
        fournisseurs.save(ancien);

        assertThat(service.fournisseursActifs())
                .extracting(Fournisseur::getNom)
                .containsExactly("Atlas Fournitures", "Nova Distribution");
    }

    // ---------- Modification (US-07) ----------

    @Test
    @DisplayName("depuis() pre-remplit le formulaire avec toutes les valeurs du produit")
    void depuisCopieTousLesChamps() {
        clavier.setDescription("Description initiale");
        produits.saveAndFlush(clavier);

        ProduitForm f = ProduitForm.depuis(clavier);

        assertThat(f.getId()).isEqualTo(clavier.getId());
        assertThat(f.estCreation()).isFalse();
        assertThat(f.getReference()).isEqualTo("REF-001");
        assertThat(f.getNom()).isEqualTo("Clavier mecanique");
        assertThat(f.getDescription()).isEqualTo("Description initiale");
        assertThat(f.getPrix()).isEqualByComparingTo("349.90");
        assertThat(f.getStockActuel()).isEqualTo(42);
        assertThat(f.getSeuil()).isEqualTo(10);
        assertThat(f.getFournisseurId()).isEqualTo(atlas.getId());
    }

    @Test
    @DisplayName("La modification met a jour nom, description, prix, seuil et fournisseur")
    void modifierMetAJourLesChampsAutorises() {
        ProduitForm f = formulaireModification(nova.getId());

        Produit modifie = service.modifier(clavier.getId(), f);

        assertThat(modifie.getNom()).isEqualTo("Clavier mecanique RGB");
        assertThat(modifie.getDescription()).isEqualTo("Nouvelle description");
        assertThat(modifie.getPrix()).isEqualByComparingTo("399.90");
        assertThat(modifie.getSeuil()).isEqualTo(15);
        assertThat(modifie.getFournisseur()).isEqualTo(nova);
        assertThat(modifie.getReference()).isEqualTo("REF-001");
        assertThat(modifie.getStockActuel()).isEqualTo(42);
    }

    @Test
    @DisplayName("La modification ignore une reference et un stock falsifies")
    void modifierIgnoreReferenceEtStockFalsifies() {
        ProduitForm f = formulaireModification(atlas.getId());
        f.setReference("PIRATE-999");
        f.setStockActuel(9999);
        f.setNom("Nom modifie");

        Produit modifie = service.modifier(clavier.getId(), f);

        assertThat(modifie.getReference()).isEqualTo("REF-001");
        assertThat(modifie.getStockActuel()).isEqualTo(42);
        assertThat(modifie.getNom()).isEqualTo("Nom modifie");
        assertThat(produits.existsByReferenceIgnoreCase("PIRATE-999")).isFalse();
    }

    @Test
    @DisplayName("Une description vide est enregistree comme null")
    void modifierDescriptionVideDevientNull() {
        clavier.setDescription("Ancienne description");
        produits.saveAndFlush(clavier);
        ProduitForm f = formulaireModification(atlas.getId());
        f.setDescription("   ");

        assertThat(service.modifier(clavier.getId(), f).getDescription()).isNull();
    }

    @Test
    @DisplayName("Changer vers un fournisseur archive est refuse")
    void modifierFournisseurArchiveRefuse() {
        Fournisseur ancien = fournisseur("Ancien Fournisseur");
        ancien.setArchive(true);
        fournisseurs.save(ancien);
        ProduitForm f = formulaireModification(ancien.getId());

        assertThatThrownBy(() -> service.modifier(clavier.getId(), f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("archive");
        assertThat(service.parId(clavier.getId()).getFournisseur()).isEqualTo(atlas);
    }

    @Test
    @DisplayName("Un fournisseur deja archive peut rester attache si on ne le change pas")
    void modifierFournisseurInchangeArchiveAccepte() {
        atlas.setArchive(true);
        fournisseurs.saveAndFlush(atlas);
        ProduitForm f = formulaireModification(atlas.getId());

        assertThat(service.modifier(clavier.getId(), f).getNom()).isEqualTo("Clavier mecanique RGB");
    }

    @Test
    @DisplayName("Modifier un produit inexistant leve une erreur metier")
    void modifierProduitInexistant() {
        ProduitForm f = formulaireModification(atlas.getId());

        assertThatThrownBy(() -> service.modifier(999_999L, f))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("Produit introuvable");
    }

    // ---------- Archivage / reactivation (US-08) ----------

    @Test
    @DisplayName("Archiver retire le produit de la liste active sans supprimer la ligne")
    void archiverRetireDeLaListeActive() {
        long avant = produits.count();

        service.archiver(clavier.getId());

        assertThat(produits.findById(clavier.getId())).isPresent();
        assertThat(produits.count()).isEqualTo(avant);
        assertThat(service.parId(clavier.getId()).isArchive()).isTrue();
        assertThat(service.rechercher("", 0, 20, "nom", "asc", false).getContent())
                .extracting(Produit::getReference)
                .doesNotContain("REF-001");
        assertThat(service.rechercher("", 0, 20, "nom", "asc", true).getContent())
                .extracting(Produit::getReference)
                .containsExactly("REF-001");
    }

    @Test
    @DisplayName("La recherche par texte respecte le filtre actif / archive")
    void rechercheParTexteRespecteLeFiltre() {
        service.archiver(clavier.getId());

        assertThat(service.rechercher("clavier", 0, 20, "nom", "asc", false).getTotalElements()).isZero();
        assertThat(service.rechercher("clavier", 0, 20, "nom", "asc", true).getTotalElements()).isEqualTo(1);
    }

    @Test
    @DisplayName("Reactiver ramene le produit dans la liste active")
    void reactiverRameneDansLaListeActive() {
        service.archiver(clavier.getId());
        service.reactiver(clavier.getId());

        assertThat(service.parId(clavier.getId()).isArchive()).isFalse();
        assertThat(service.rechercher("", 0, 20, "nom", "asc", false).getTotalElements()).isEqualTo(4);
        assertThat(service.rechercher("", 0, 20, "nom", "asc", true).getTotalElements()).isZero();
    }

    @Test
    @DisplayName("Archiver deux fois un produit est sans effet")
    void archiverDeuxFoisEstIdempotent() {
        service.archiver(clavier.getId());
        service.archiver(clavier.getId());

        assertThat(produits.count()).isEqualTo(4);
        assertThat(service.parId(clavier.getId()).isArchive()).isTrue();
    }

    @Test
    @DisplayName("Reactiver un produit actif est sans effet")
    void reactiverProduitActifEstIdempotent() {
        service.reactiver(clavier.getId());

        assertThat(produits.count()).isEqualTo(4);
        assertThat(service.parId(clavier.getId()).isArchive()).isFalse();
    }

    @Test
    @DisplayName("Le filtre actif / archive est applique avant tri et pagination")
    void filtreRespecteAvecTriEtPagination() {
        service.archiver(clavier.getId());
        Long ecranId = produits.findAll().stream()
                .filter(p -> "REF-003".equals(p.getReference()))
                .findFirst()
                .orElseThrow()
                .getId();
        service.archiver(ecranId);

        Page<Produit> actifs = service.rechercher("", 0, 2, "nom", "asc", false);
        assertThat(actifs.getTotalElements()).isEqualTo(2);
        assertThat(actifs.getContent()).extracting(Produit::getReference)
                .containsExactly("REF-004", "REF-002");

        Page<Produit> archives = service.rechercher("", 0, 20, "nom", "desc", true);
        assertThat(archives.getTotalElements()).isEqualTo(2);
        // "Ecran 27 pouces" (REF-003) precede "Clavier mecanique" (REF-001) en ordre decroissant.
        assertThat(archives.getContent()).extracting(Produit::getReference)
                .containsExactly("REF-003", "REF-001");
    }

    @Test
    @DisplayName("findByArchiveFalseOrderByNomAsc ne renvoie que les produits actifs")
    void findByArchiveFalseOrderByNomAsc() {
        service.archiver(clavier.getId());

        assertThat(produits.findByArchiveFalseOrderByNomAsc())
                .extracting(Produit::getReference)
                .containsExactly("REF-004", "REF-003", "REF-002");
    }

    @Test
    @DisplayName("Un produit archive ne peut plus etre modifie")
    void modifierProduitArchiveRefuse() {
        service.archiver(clavier.getId());

        assertThatThrownBy(() -> service.modifier(clavier.getId(), formulaireModification(atlas.getId())))
                .isInstanceOf(MetierException.class)
                .hasMessageContaining("reactivez-le");
        assertThat(service.parId(clavier.getId()).getNom()).isEqualTo("Clavier mecanique");
    }

    // ---------- Fiche detaillee (US-10 / SAD-10) ----------

    @Test
    @DisplayName("parId charge le produit avec son fournisseur")
    void parIdChargeLeFournisseur() {
        Produit charge = service.parId(clavier.getId());

        assertThat(charge.getReference()).isEqualTo("REF-001");
        assertThat(charge.getFournisseur()).isNotNull();
        assertThat(charge.getFournisseur().getNom()).isEqualTo("Atlas Fournitures");
    }

    @Test
    @DisplayName("parId leve une erreur metier pour un identifiant inconnu")
    void parIdInconnuLeveUneErreur() {
        assertThatThrownBy(() -> service.parId(999_999L))
                .isInstanceOf(MetierException.class)
                .hasMessage("Produit introuvable.");
    }

    @Test
    @DisplayName("La valeur du stock est le prix multiplie par la quantite")
    void valeurStockCalculee() {
        assertThat(clavier.getValeurStock()).isEqualByComparingTo("14695.80");
    }

    @Test
    @DisplayName("Sans mouvement, la fiche renvoie une liste vide")
    void derniersMouvementsVide() {
        assertThat(service.derniersMouvements(clavier.getId())).isEmpty();
    }

    @Test
    @DisplayName("derniersMouvements renvoie 10 elements maximum, tries du plus recent au plus ancien")
    void derniersMouvementsLimitesEtTries() {
        // La date n'a pas de setter : elle est fixee par reflection pour maitriser l'ordre.
        for (int jour = 1; jour <= 12; jour++) {
            MouvementStock mouvement = new MouvementStock(
                    clavier, jour, jour % 2 == 0 ? "SORTIE" : "ENTREE",
                    "Motif " + jour, "gestionnaire");
            ReflectionTestUtils.setField(mouvement, "date",
                    Instant.parse("2026-01-%02dT10:00:00Z".formatted(jour)));
            mouvements.saveAndFlush(mouvement);
        }
        MouvementStock autre = new MouvementStock(
                creer("REF-099", "Autre produit", "10.00", 5, 1, atlas),
                1, "ENTREE", "Motif autre produit", "admin");
        ReflectionTestUtils.setField(autre, "date", Instant.parse("2026-02-01T10:00:00Z"));
        mouvements.saveAndFlush(autre);

        List<MouvementStock> resultat = service.derniersMouvements(clavier.getId());

        assertThat(resultat).hasSize(10);
        assertThat(resultat).extracting(MouvementStock::getMotif)
                .containsExactly("Motif 12", "Motif 11", "Motif 10", "Motif 9", "Motif 8",
                        "Motif 7", "Motif 6", "Motif 5", "Motif 4", "Motif 3")
                .doesNotContain("Motif autre produit");
    }
}
