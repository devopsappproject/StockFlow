package ma.isga.stockflow.model;

public enum StatutCommande {
    EN_ATTENTE("En attente"),
    CONFIRMEE("Confirmée"),
    LIVREE("Livrée"),
    ANNULEE("Annulée");

    private final String libelle;

    StatutCommande(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}