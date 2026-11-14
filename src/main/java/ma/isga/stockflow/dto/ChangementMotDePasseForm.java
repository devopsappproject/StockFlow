package ma.isga.stockflow.dto;

import jakarta.validation.constraints.NotBlank;

/** Formulaire de changement de mot de passe (US-04). */
public class ChangementMotDePasseForm {

    @NotBlank(message = "Le mot de passe actuel est obligatoire.")
    private String motDePasseActuel;

    @NotBlank(message = "Le nouveau mot de passe est obligatoire.")
    private String nouveauMotDePasse;

    @NotBlank(message = "La confirmation est obligatoire.")
    private String confirmation;

    public String getMotDePasseActuel() { return motDePasseActuel; }
    public void setMotDePasseActuel(String v) { this.motDePasseActuel = v; }

    public String getNouveauMotDePasse() { return nouveauMotDePasse; }
    public void setNouveauMotDePasse(String v) { this.nouveauMotDePasse = v; }

    public String getConfirmation() { return confirmation; }
    public void setConfirmation(String v) { this.confirmation = v; }
}
