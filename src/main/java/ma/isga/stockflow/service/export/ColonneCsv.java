package ma.isga.stockflow.service.export;

import java.util.function.Function;

/**
 * Une colonne d'un export CSV : un en-tete et la facon d'extraire la valeur
 * correspondante depuis une entite (SAD-37 / TECH-08).
 *
 * <p>Chaque module declare ses colonnes, le service d'export ne connait ni les
 * entites ni leur contenu. Exemple :</p>
 *
 * <pre>
 * List&lt;ColonneCsv&lt;Produit&gt;&gt; colonnes = List.of(
 *         ColonneCsv.de("Reference", Produit::getReference),
 *         ColonneCsv.de("Nom",       Produit::getNom),
 *         ColonneCsv.de("Prix",      p -&gt; FormatCsv.montant(p.getPrix())));
 * </pre>
 *
 * @param <T>    type de l'entite exportee
 * @param entete libelle affiche sur la premiere ligne du fichier
 * @param valeur extraction de la valeur ; peut retourner null (cellule vide)
 */
public record ColonneCsv<T>(String entete, Function<T, String> valeur) {

    public ColonneCsv {
        if (entete == null || entete.isBlank()) {
            throw new IllegalArgumentException("L'en-tete d'une colonne est obligatoire.");
        }
        if (valeur == null) {
            throw new IllegalArgumentException("La fonction d'extraction est obligatoire.");
        }
    }

    /** Fabrique courte, plus lisible qu'un appel au constructeur. */
    public static <T> ColonneCsv<T> de(String entete, Function<T, String> valeur) {
        return new ColonneCsv<>(entete, valeur);
    }

    /**
     * Extrait la valeur pour une ligne donnee, en absorbant les null.
     * Une entite incomplete produit une cellule vide, jamais une exception.
     */
    public String extraire(T ligne) {
        if (ligne == null) {
            return "";
        }
        String brut = valeur.apply(ligne);
        return brut == null ? "" : brut;
    }
}
