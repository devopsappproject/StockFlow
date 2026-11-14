package ma.isga.stockflow.model;

/**
 * Roles de l'application (US-01, US-05).
 * Spring Security attend des autorites prefixees par "ROLE_".
 */
public enum Role {

    ADMINISTRATEUR("Administrateur"),
    GESTIONNAIRE("Gestionnaire de stock");

    private final String libelle;

    Role(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    public String getAuthority() {
        return "ROLE_" + name();
    }
}
