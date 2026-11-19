package ma.isga.stockflow.service.export;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Formatage des valeurs placees dans un export CSV (SAD-37 / TECH-08).
 *
 * <p>Centralise ici pour que tous les modules produisent exactement le meme
 * rendu : les dates au format JJ/MM/AAAA HH:mm et les montants a deux
 * decimales.</p>
 *
 * <p>Le separateur decimal est la virgule, conformement a l'usage francais.
 * C'est precisement pour cela que le separateur de colonnes est le
 * point-virgule et non la virgule : les deux ne peuvent pas etre confondus
 * a l'ouverture dans Excel.</p>
 */
public final class FormatCsv {

    /** Format impose par les criteres d'acceptation : JJ/MM/AAAA HH:mm. */
    public static final DateTimeFormatter DATE_HEURE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Variante sans heure, pour les champs de type date seule. */
    public static final DateTimeFormatter DATE_SEULE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private FormatCsv() {
        // classe utilitaire
    }

    // ---------- Dates ----------

    public static String date(LocalDateTime valeur) {
        return valeur == null ? "" : DATE_HEURE.format(valeur);
    }

    /** Une date seule est rendue a minuit, pour rester coherent avec le format impose. */
    public static String date(LocalDate valeur) {
        return valeur == null ? "" : DATE_HEURE.format(valeur.atStartOfDay());
    }

    /** Un instant est converti dans le fuseau du serveur avant formatage. */
    public static String date(Instant valeur) {
        return valeur == null ? "" : DATE_HEURE.format(LocalDateTime.ofInstant(valeur, ZoneId.systemDefault()));
    }

    /** Date sans heure, lorsque l'heure n'a pas de sens pour la colonne. */
    public static String jour(LocalDate valeur) {
        return valeur == null ? "" : DATE_SEULE.format(valeur);
    }

    // ---------- Nombres ----------

    /**
     * Montant a deux decimales, virgule decimale.
     * Arrondi au plus proche (HALF_UP), comme un montant affiche a l'ecran.
     */
    public static String montant(BigDecimal valeur) {
        if (valeur == null) {
            return "";
        }
        return valeur.setScale(2, RoundingMode.HALF_UP).toPlainString().replace('.', ',');
    }

    public static String entier(Integer valeur) {
        return valeur == null ? "" : String.valueOf(valeur);
    }

    public static String entier(int valeur) {
        return String.valueOf(valeur);
    }

    // ---------- Textes ----------

    public static String texte(String valeur) {
        return valeur == null ? "" : valeur;
    }

    /** Rend un booleen lisible par un humain plutot que "true"/"false". */
    public static String ouiNon(boolean valeur) {
        return valeur ? "Oui" : "Non";
    }
}
