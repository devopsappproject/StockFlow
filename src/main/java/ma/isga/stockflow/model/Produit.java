package ma.isga.stockflow.model;

import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;

import java.math.BigDecimal;

/**
 * Produit du catalogue StockFlow.
 *
 * Couvre la consultation et la recherche des produits : reference unique,
 * nom, prix, stock courant, seuil de reapprovisionnement et fournisseur.
 *
 * La reference est unique et indexee, le nom est indexe : la recherche
 * (nom / reference / fournisseur) et le tri restent performants meme avec
 * un volume de donnees consequent.
 */
@Entity
@Table(
        name = "produit",
        uniqueConstraints = @UniqueConstraint(name = "uk_produit_reference", columnNames = "reference"),
        indexes = {
                @Index(name = "idx_produit_nom", columnList = "nom"),
                @Index(name = "idx_produit_reference", columnList = "reference")
        }
)
public class Produit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Reference interne, unique (ex. "REF-001"). */
    @Column(nullable = false, length = 50)
    private String reference;

    @Column(nullable = false, length = 150)
    private String nom;

    /** Description facultative, saisie dans le formulaire d'ajout (US-06). */
    @Column(length = 1000)
    private String description;

    /** Prix de vente, celui facture au client lors d'une sortie de stock. */
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal prix;

    /**
     * Prix d'achat unitaire, utilise pour calculer la marge (SAD-28).
     *
     * Le defaut SQL permet d'ajouter la colonne a une table deja peuplee :
     * les produits existants demarrent a 0, la marge est alors egale au
     * chiffre d'affaires jusqu'a ce que le prix d'achat soit saisi.
     */
    @Column(name = "prix_achat", nullable = false, precision = 12, scale = 2)
    @ColumnDefault("0")
    private BigDecimal prixAchat = BigDecimal.ZERO;

    @Column(name = "stock_actuel", nullable = false)
    private int stockActuel;

    /** Seuil a partir duquel le produit doit etre reapprovisionne. */
    @Column(nullable = false)
    private int seuil;

    /**
     * Un produit archive reste dans l'historique mais n'est plus actif.
     * Le defaut SQL permet d'ajouter la colonne a une table deja peuplee.
     */
    @Column(name = "archive", nullable = false)
    @ColumnDefault("false")
    private boolean archive = false;

    /**
     * Fournisseur du produit. Facultatif : un produit peut exister sans
     * fournisseur renseigne. Requis pour la recherche par fournisseur.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "id_fournisseur")
    private Fournisseur fournisseur;

    protected Produit() {
        // requis par JPA
    }

    public Produit(String reference, String nom, BigDecimal prix,
                   int stockActuel, int seuil, Fournisseur fournisseur) {
        this.reference = reference;
        this.nom = nom;
        this.prix = prix;
        this.stockActuel = stockActuel;
        this.seuil = seuil;
        this.fournisseur = fournisseur;
    }

    // ---------- Regles metier ----------

    /**
     * Le produit est-il sous son seuil de reapprovisionnement ?
     *
     * Regle retenue : le stock est considere insuffisant des qu'il atteint le
     * seuil ({@code stockActuel <= seuil}), afin de declencher l'alerte avant
     * la rupture.
     */
    public boolean estSousSeuil() {
        return stockActuel <= seuil;
    }

    /** Rupture seche : plus aucune unite disponible (SAD-28). */
    public boolean estEnRupture() {
        return stockActuel <= 0;
    }

    /**
     * Marge degagee par la vente d'une unite : prix de vente moins prix
     * d'achat. Vaut le prix de vente tant que le prix d'achat n'est pas
     * renseigne, et peut etre negative si le produit est vendu a perte.
     */
    public BigDecimal margeUnitaire() {
        BigDecimal achat = prixAchat == null ? BigDecimal.ZERO : prixAchat;
        BigDecimal vente = prix == null ? BigDecimal.ZERO : prix;
        return vente.subtract(achat);
    }

    /**
     * Valeur commerciale du stock courant (prix unitaire x quantite).
     *
     * <p>Cette propriete est calculee : elle n'est pas persistee et ne doit
     * donc pas etre modifiee par un formulaire. Elle est affichee sur la fiche
     * detaillee d'un produit (US-10).</p>
     */
    public BigDecimal getValeurStock() {
        return prix == null ? BigDecimal.ZERO : prix.multiply(BigDecimal.valueOf(stockActuel));
    }

    // ---------- Accesseurs ----------

    public Long getId() { return id; }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getPrix() { return prix; }
    public void setPrix(BigDecimal prix) { this.prix = prix; }

    public BigDecimal getPrixAchat() { return prixAchat; }
    public void setPrixAchat(BigDecimal prixAchat) {
        this.prixAchat = prixAchat == null ? BigDecimal.ZERO : prixAchat;
    }

    public int getStockActuel() { return stockActuel; }
    public void setStockActuel(int stockActuel) { this.stockActuel = stockActuel; }

    public int getSeuil() { return seuil; }
    public void setSeuil(int seuil) { this.seuil = seuil; }

    public boolean isArchive() { return archive; }
    public void setArchive(boolean archive) { this.archive = archive; }

    public Fournisseur getFournisseur() { return fournisseur; }
    public void setFournisseur(Fournisseur fournisseur) { this.fournisseur = fournisseur; }
}
