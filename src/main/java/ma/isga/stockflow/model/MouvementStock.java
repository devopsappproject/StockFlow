package ma.isga.stockflow.model;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Entity
@Table(indexes = @Index(name = "idx_mouvement_produit_date", columnList = "produit_id, date"))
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

    /**
     * Date convertie dans le fuseau du serveur pour l'affichage
     * ({@code dd/MM/yyyy HH:mm} dans la fiche produit). Un {@link Instant}
     * seul ne porte pas d'heure locale : cette propriete de presentation
     * evite toute ambiguite dans la vue.
     */
    public LocalDateTime getDateLocale() {
        return date == null ? null : LocalDateTime.ofInstant(date, ZoneId.systemDefault());
    }
}
