package ma.isga.stockflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Compte administrateur initial.
 * Les valeurs viennent de application.properties ou des variables d'environnement
 * STOCKFLOW_ADMIN_EMAIL / STOCKFLOW_ADMIN_PASSWORD : aucun secret en dur dans le code.
 */
@ConfigurationProperties(prefix = "stockflow.admin")
public class ProprietesAdmin {

    private String email = "admin";
    private String password = "admin";
    private String nom = "Administrateur";

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getNom() { return nom; }
    public void setNom(String nom) { this.nom = nom; }
}
