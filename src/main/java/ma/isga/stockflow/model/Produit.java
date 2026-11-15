package ma.isga.stockflow.model;

import jakarta.persistence.*;

@Entity
public class Produit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private long seuilAlerte;

    public long getSeuilAlerte() {
        return seuilAlerte;
    }

    public void setSeuilAlerte(long seuilAlerte) {
        if (seuilAlerte < 0) throw new IllegalArgumentException("Seuil negatif");
        this.seuilAlerte = seuilAlerte;
    }

    public Long getId() {
        return id;
    }

    @Column(nullable = false)
    private String nom;

    public String getNom() {
        return nom;
    }

    public void setNom(String value) {
        nom = value;
    }

    @Column(nullable = false)
    private long stock;

    public long getStock() {
        return stock;
    }

    public void setStock(long value) {
        stock = value;
    }

    @ManyToOne(optional = false)
    private Fournisseur fournisseur;

    public Fournisseur getFournisseur() {
        return fournisseur;
    }

    public void setFournisseur(Fournisseur value) {
        fournisseur = value;
    }
}
