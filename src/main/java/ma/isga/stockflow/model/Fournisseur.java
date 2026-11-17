package ma.isga.stockflow.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import org.hibernate.annotations.ColumnDefault;

@Entity
public class Fournisseur {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    public Long getId() {
        return id;
    }

    @NotBlank
    @Size(max = 150)
    @Column(length = 254)
    private String nom;

    public String getNom() {
        return nom;
    }

    public void setNom(String value) {
        nom = value == null ? null : value.trim();
    }

    @Size(max = 150)
    @Column(length = 254)
    private String contact;

    public String getContact() {
        return contact;
    }

    public void setContact(String value) {
        contact = value == null ? null : value.trim();
    }

    @NotBlank
    @Email
    @Size(max = 254)
    @Column(length = 254)
    private String email;

    public String getEmail() {
        return email;
    }

    public void setEmail(String value) {
        email = value == null ? null : value.trim();
    }

    @Pattern(
            regexp = "^$|(?=(?:[^0-9]*[0-9]){6,})[+0-9() .-]{6,30}",
            message = "Telephone invalide")
    @Column(length = 254)
    private String telephone;

    public String getTelephone() {
        return telephone;
    }

    public void setTelephone(String value) {
        telephone = value == null ? null : value.trim();
    }

    @Size(max = 500)
    @Column(length = 500)
    private String adresse;

    public String getAdresse() {
        return adresse;
    }

    public void setAdresse(String value) {
        adresse = value == null ? null : value.trim();
    }

    /**
     * Un fournisseur archive reste dans l'historique mais n'est plus propose.
     * Le defaut SQL permet d'ajouter la colonne a une table deja peuplee
     * (ddl-auto=update) sans laisser de valeurs NULL aux anciennes lignes.
     */
    @ColumnDefault("false")
    private boolean archive = false;

    public boolean isArchive() {
        return archive;
    }

    public void setArchive(boolean value) {
        archive = value;
    }
}
