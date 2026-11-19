package ma.isga.stockflow.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class MouvementStock {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false)
    private Produit produit;
    @Column(nullable = false)
    private int quantite;
    @Column(nullable = false)
    private String type;
    @Column(nullable = false)
    private String utilisateur;
    @Column(length = 500)
    private String motif;
    @Column(nullable = false)
    private Instant date = Instant.now();

    protected MouvementStock() {}
    public MouvementStock(Produit produit, int quantite, String type, String motif, String utilisateur) {
        this.produit = produit;
        this.quantite = quantite;
        this.type = type;
        this.motif = motif;
        this.utilisateur = utilisateur;
    }
    public Long getId() { return id; }
    public Produit getProduit() { return produit; }
    public int getQuantite() { return quantite; }
    public String getType() { return type; }
    public String getMotif() { return motif; }
    public String getUtilisateur() { return utilisateur; }
    public Instant getDate() { return date; }
}
