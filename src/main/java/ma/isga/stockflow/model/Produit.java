package ma.isga.stockflow.model;

import jakarta.persistence.*;

@Entity
public class Produit {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    public Long getId() { return id; }

    @Column(nullable=false)
    private String nom;
    public String getNom() { return nom; }
    public void setNom(String value) { nom = value; }

    @Column(nullable=false)
    private long stock;
    public long getStock() { return stock; }
    public void setStock(long value) { stock = value; }

    @ManyToOne(optional=false)
    private Fournisseur fournisseur;
    public Fournisseur getFournisseur() { return fournisseur; }
    public void setFournisseur(Fournisseur value) { fournisseur = value; }
}
