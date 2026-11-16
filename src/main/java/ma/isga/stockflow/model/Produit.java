package ma.isga.stockflow.model;

import jakarta.persistence.*;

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

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal prix;

    @Column(name = "stock_actuel", nullable = false)
    private int stockActuel;

    /** Seuil a partir duquel le produit doit etre reapprovisionne. */
    @Column(nullable = false)
    private int seuil;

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

    // ---------- Accesseurs ----------

    public Long getId() { return id; }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public BigDecimal getPrix() { return prix; }
    public void setPrix(BigDecimal prix) { this.prix = prix; }

    public int getStockActuel() { return stockActuel; }
    public void setStockActuel(int stockActuel) { this.stockActuel = stockActuel; }

    public int getSeuil() { return seuil; }
    public void setSeuil(int seuil) { this.seuil = seuil; }

    public Fournisseur getFournisseur() { return fournisseur; }
    public void setFournisseur(Fournisseur fournisseur) { this.fournisseur = fournisseur; }
}
