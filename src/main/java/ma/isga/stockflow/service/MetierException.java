package ma.isga.stockflow.service;

/** Erreur de regle metier destinee a etre affichee a l'utilisateur. */
public class MetierException extends RuntimeException {

    public MetierException(String message) {
        super(message);
    }
}
