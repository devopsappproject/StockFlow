package ma.isga.stockflow.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;

/**
 * Formulaire de creation / modification d'un compte (US-01).
 * Les validations sont declaratives et rejouees cote serveur.
 */
public class UtilisateurForm {

    private Long id;

    @NotBlank(message = "Le nom est obligatoire.")
    @Size(max = 100, message = "Le nom ne peut pas depasser 100 caracteres.")
    private String nom;

    @NotBlank(message = "L'email est obligatoire.")
    @Email(message = "Le format de l'email est invalide.")
    @Size(max = 150, message = "L'email ne peut pas depasser 150 caracteres.")
    private String email;

    @NotNull(message = "Le role est obligatoire.")
    private Role role = Role.GESTIONNAIRE;

    private boolean actif = true;

    /** Obligatoire a la creation, laisse vide en modification. */
    private String motDePasse;

    public UtilisateurForm() {
    }

    public static UtilisateurForm depuis(Utilisateur u) {
        UtilisateurForm f = new UtilisateurForm();
        f.id = u.getId();
        f.nom = u.getNom();
        f.email = u.getEmail();
        f.role = u.getRole();
        f.actif = u.isActif();
        return f;
    }

    public boolean estCreation() {
        return id == null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public boolean isActif() { return actif; }
    public void setActif(boolean actif) { this.actif = actif; }

    public String getMotDePasse() { return motDePasse; }
    public void setMotDePasse(String motDePasse) { this.motDePasse = motDePasse; }
}
