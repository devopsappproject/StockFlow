package ma.isga.stockflow.dto;

import java.math.BigDecimal;

public class ProduitOption {

    private final Long id;
    private final String reference;
    private final String nom;
    private final BigDecimal prix;

    public ProduitOption(Long id, String reference, String nom, BigDecimal prix) {
        this.id = id;
        this.reference = reference;
        this.nom = nom;
        this.prix = prix;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public String getNom() { return nom; }
    public BigDecimal getPrix() { return prix; }
}
