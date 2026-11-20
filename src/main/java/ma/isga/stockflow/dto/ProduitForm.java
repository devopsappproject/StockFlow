package ma.isga.stockflow.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.isga.stockflow.model.Produit;

import java.math.BigDecimal;

/**
 * Formulaire d'ajout et de modification d'un produit (US-06, US-07).
 * Les validations sont declaratives et rejouees cote serveur par le controleur.
 * Les memes regles s'appliquent dans les deux modes.
 */
public class ProduitForm {

    private Long id;

    @NotBlank(message = "La reference est obligatoire.")
    @Size(max = 50, message = "La reference ne peut pas depasser 50 caracteres.")
    private String reference;

    @NotBlank(message = "Le nom est obligatoire.")
    @Size(max = 150, message = "Le nom ne peut pas depasser 150 caracteres.")
    private String nom;

    @Size(max = 1000, message = "La description ne peut pas depasser 1000 caracteres.")
    private String description;

    @NotNull(message = "Le prix est obligatoire.")
    @DecimalMin(value = "0.00", inclusive = false,
            message = "Le prix doit etre strictement positif.")
    @Digits(integer = 8, fraction = 2,
            message = "Le prix doit comporter au plus 8 chiffres entiers et 2 decimales.")
    private BigDecimal prix;

    /** Prix d'achat unitaire, base du calcul de marge (SAD-28). Facultatif. */
    @DecimalMin(value = "0.00", message = "Le prix d'achat ne peut pas etre negatif.")
    @Digits(integer = 8, fraction = 2,
            message = "Le prix d'achat doit comporter au plus 8 chiffres entiers et 2 decimales.")
    private BigDecimal prixAchat;

    @NotNull(message = "La quantite initiale est obligatoire.")
    @Min(value = 0, message = "La quantite initiale ne peut pas etre negative.")
    private Integer stockActuel;

    @NotNull(message = "Le seuil est obligatoire.")
    @Min(value = 0, message = "Le seuil ne peut pas etre negatif.")
    private Integer seuil;

    @NotNull(message = "Le fournisseur est obligatoire.")
    private Long fournisseurId;

    public ProduitForm() {
    }

    /** Pre-remplit le formulaire a partir d'un produit existant (US-07). */
    public static ProduitForm depuis(Produit p) {
        ProduitForm f = new ProduitForm();
        f.id = p.getId();
        f.reference = p.getReference();
        f.nom = p.getNom();
        f.description = p.getDescription();
        f.prixAchat = p.getPrixAchat();
        f.prix = p.getPrix();
        f.stockActuel = p.getStockActuel();
        f.seuil = p.getSeuil();
        f.fournisseurId = p.getFournisseur() == null ? null : p.getFournisseur().getId();
        return f;
    }

    public boolean estCreation() {
        return id == null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getPrix() { return prix; }
    public void setPrix(BigDecimal prix) { this.prix = prix; }

    public BigDecimal getPrixAchat() { return prixAchat; }
    public void setPrixAchat(BigDecimal prixAchat) { this.prixAchat = prixAchat; }

    public Integer getStockActuel() { return stockActuel; }
    public void setStockActuel(Integer stockActuel) { this.stockActuel = stockActuel; }

    public Integer getSeuil() { return seuil; }
    public void setSeuil(Integer seuil) { this.seuil = seuil; }

    public Long getFournisseurId() { return fournisseurId; }
    public void setFournisseurId(Long fournisseurId) { this.fournisseurId = fournisseurId; }
}
