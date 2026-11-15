package ma.isga.stockflow.model;

import jakarta.persistence.*;

@Entity
public class Mouvement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    public Long getId() {
        return id;
    }

    @ManyToOne(optional = false)
    private Produit produit;

    public Produit getProduit() {
        return produit;
    }

    public void setProduit(Produit value) {
        produit = value;
    }

    @Column(nullable = false)
    private String type;

    public String getType() {
        return type;
    }

    public void setType(String value) {
        type = value;
    }

    @Column(nullable = false)
    private long quantite;

    public long getQuantite() {
        return quantite;
    }

    public void setQuantite(long value) {
        quantite = value;
    }

    @Column(length = 500)
    private String motif;

    public String getMotif() {
        return motif;
    }

    public void setMotif(String value) {
        motif = value;
    }

    @Column(nullable = false)
    private String utilisateur;

    public String getUtilisateur() {
        return utilisateur;
    }

    public void setUtilisateur(String value) {
        utilisateur = value;
    }

    @Column(nullable = false)
    private java.time.Instant date = java.time.Instant.now();

    public java.time.Instant getDate() {
        return date;
    }

    public void setDate(java.time.Instant value) {
        date = value;
    }
}
