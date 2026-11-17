package ma.isga.stockflow.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public class LigneCommandeForm {

    @NotNull(message = "Le produit est obligatoire.")
    private Long produitId;

    @NotNull(message = "La quantite est obligatoire.")
    @Min(value = 1, message = "La quantite doit etre au moins 1.")
    private Integer quantite;

    @NotNull(message = "Le prix unitaire est obligatoire.")
    @DecimalMin(value = "0.01", message = "Le prix unitaire doit etre strictement positif.")
    @Digits(integer = 8, fraction = 2,
            message = "Le prix unitaire doit comporter au plus 8 chiffres entiers et 2 decimales.")
    private BigDecimal prixUnitaire;

    public boolean estVide() {
        return produitId == null && quantite == null && prixUnitaire == null;
    }

    public Long getProduitId() { return produitId; }
    public void setProduitId(Long produitId) { this.produitId = produitId; }

    public Integer getQuantite() { return quantite; }
    public void setQuantite(Integer quantite) { this.quantite = quantite; }

    public BigDecimal getPrixUnitaire() { return prixUnitaire; }
    public void setPrixUnitaire(BigDecimal prixUnitaire) { this.prixUnitaire = prixUnitaire; }
}
