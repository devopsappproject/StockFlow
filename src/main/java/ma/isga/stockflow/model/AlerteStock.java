package ma.isga.stockflow.model;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
public class AlerteStock {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private Produit produit;

    private Instant date = Instant.now();
    private boolean resolue;

    protected AlerteStock() {}

    public AlerteStock(Produit produit) {
        this.produit = produit;
    }

    public Long getId() {
        return id;
    }

    public Produit getProduit() {
        return produit;
    }

    public Instant getDate() {
        return date;
    }

    public boolean isResolue() {
        return resolue;
    }
}
