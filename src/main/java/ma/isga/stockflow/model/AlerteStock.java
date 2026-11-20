package ma.isga.stockflow.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "alerte_stock", indexes = {
        @Index(name = "idx_alerte_produit_resolue", columnList = "id_produit, resolue")
})
public class AlerteStock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_alerte")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_produit", nullable = false)
    private Produit produit;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(name = "stock_actuel", nullable = false)
    private int stockActuel;

    @Column(nullable = false)
    private int seuil;

    @Column(nullable = false)
    private boolean resolue = false;

    @Column(name = "date_creation", nullable = false)
    private LocalDateTime dateCreation = LocalDateTime.now();

    @Column(name = "date_resolution")
    private LocalDateTime dateResolution;

    protected AlerteStock() {
    }

    public AlerteStock(Produit produit, int stockActuel, int seuil, String message) {
        this.produit = produit;
        this.stockActuel = stockActuel;
        this.seuil = seuil;
        this.message = message;
    }

    public void resoudre() {
        if (!resolue) {
            this.resolue = true;
            this.dateResolution = LocalDateTime.now();
        }
    }

    public void actualiser(int stockActuel, int seuil, String message) {
        this.stockActuel = stockActuel;
        this.seuil = seuil;
        this.message = message;
    }

    public Long getId() { return id; }

    public Produit getProduit() { return produit; }

    public String getMessage() { return message; }

    public int getStockActuel() { return stockActuel; }

    public int getSeuil() { return seuil; }

    public boolean isResolue() { return resolue; }

    public LocalDateTime getDateCreation() { return dateCreation; }

    public LocalDateTime getDateResolution() { return dateResolution; }
}