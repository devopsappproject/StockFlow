package ma.isga.stockflow.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Politique de securite des mots de passe (US-02, US-04).
 * Centralisee ici pour etre appliquee partout de la meme facon.
 */
@Component
public class PolitiqueMotDePasse {

    public static final int LONGUEUR_MIN = 8;

    public static final String DESCRIPTION =
            "Au moins " + LONGUEUR_MIN + " caracteres, avec une majuscule, une minuscule et un chiffre.";

    /** Retourne la liste des violations ; vide si le mot de passe est conforme. */
    public List<String> valider(String motDePasse) {
        List<String> erreurs = new ArrayList<>();
        if (motDePasse == null || motDePasse.isBlank()) {
            erreurs.add("Le mot de passe est obligatoire.");
            return erreurs;
        }
        if (motDePasse.length() < LONGUEUR_MIN) {
            erreurs.add("Le mot de passe doit contenir au moins " + LONGUEUR_MIN + " caracteres.");
        }
        if (motDePasse.chars().noneMatch(Character::isUpperCase)) {
            erreurs.add("Le mot de passe doit contenir au moins une majuscule.");
        }
        if (motDePasse.chars().noneMatch(Character::isLowerCase)) {
            erreurs.add("Le mot de passe doit contenir au moins une minuscule.");
        }
        if (motDePasse.chars().noneMatch(Character::isDigit)) {
            erreurs.add("Le mot de passe doit contenir au moins un chiffre.");
        }
        return erreurs;
    }

    public boolean estConforme(String motDePasse) {
        return valider(motDePasse).isEmpty();
    }
}
