package ma.isga.stockflow.model;

import jakarta.persistence.*;

@Entity
public class Commande {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    public Long getId() {
        return id;
    }

    @Column(nullable = false, unique = true)
    private String reference;

    public String getReference() {
        return reference;
    }

    public void setReference(String value) {
        reference = value;
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutCommande statut = StatutCommande.EN_ATTENTE;

    public StatutCommande getStatut() {
        return statut;
    }

    public void setStatut(StatutCommande value) {
        statut = value;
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
