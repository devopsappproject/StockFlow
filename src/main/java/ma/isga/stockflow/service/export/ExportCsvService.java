package ma.isga.stockflow.service.export;

import org.springframework.stereotype.Service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Service generique d'export CSV, reutilisable par tous les modules
 * (SAD-37 / TECH-08).
 *
 * <p>Le service ne connait aucune entite : l'appelant fournit les donnees et
 * la liste des colonnes ({@link ColonneCsv}). Il est donc utilisable tel quel
 * par les produits, fournisseurs, mouvements, commandes, alertes et
 * utilisateurs.</p>
 *
 * <p><b>Compatibilite Excel.</b> Le fichier est encode en UTF-8 precede d'un
 * BOM et utilise le point-virgule comme separateur : sans le BOM, Excel lit un
 * fichier UTF-8 comme du Windows-1252 et abime les accents.</p>
 *
 * <p><b>Volumetrie.</b> L'ecriture consomme un {@link Stream} paresseux et
 * ecrit au fil de l'eau, sans jamais materialiser la totalite des lignes en
 * memoire. Un export de plusieurs centaines de milliers de lignes ne consomme
 * donc que la taille du tampon d'ecriture. Une surcharge acceptant une
 * {@link Collection} existe pour les petits volumes deja charges.</p>
 */
@Service
public class ExportCsvService {

    /** Separateur de colonnes, impose pour une ouverture correcte dans Excel. */
    public static final char SEPARATEUR = ';';

    /** Marqueur d'ordre des octets UTF-8, sans lequel Excel abime les accents. */
    public static final String BOM = "﻿";

    /** Fin de ligne CRLF, conformement au RFC 4180. */
    public static final String FIN_DE_LIGNE = "\r\n";

    /** Caracteres qui obligent a entourer la valeur de guillemets. */
    private static final char[] CARACTERES_A_PROTEGER = {SEPARATEUR, '"', '\n', '\r'};

    /** Horodatage du nom de fichier : stockflow_<module>_AAAAMMJJ_HHmm.csv */
    private static final DateTimeFormatter HORODATAGE_FICHIER =
            DateTimeFormatter.ofPattern("yyyyMMdd_HHmm");

    private static final int LIGNES_PAR_VIDAGE = 500;

    // ---------- Ecriture ----------

    /**
     * Ecrit un export complet (BOM, en-tetes, lignes) dans le flux fourni.
     *
     * <p>Le flux de donnees est ferme a la fin, ce qui libere le curseur JDBC
     * lorsqu'il provient d'un {@code Stream} de repository.</p>
     *
     * @param donnees  lignes a exporter, consommees paresseusement
     * @param colonnes colonnes du fichier, dans l'ordre d'apparition
     * @param sortie   flux de destination ; n'est pas ferme par cette methode
     */
    public <T> void ecrire(Stream<T> donnees, List<ColonneCsv<T>> colonnes, OutputStream sortie) {
        if (colonnes == null || colonnes.isEmpty()) {
            throw new IllegalArgumentException("Au moins une colonne est necessaire pour un export.");
        }
        // Le Writer n'est volontairement pas ferme : fermer un Writer ferme le
        // flux sous-jacent, or la reponse HTTP appartient au conteneur.
        Writer writer = new BufferedWriter(new OutputStreamWriter(sortie, StandardCharsets.UTF_8), 8192);
        try (Stream<T> flux = donnees) {
            writer.write(BOM);
            ecrireLigne(writer, colonnes.stream().map(ColonneCsv::entete).toList());

            int compteur = 0;
            var iterateur = flux.iterator();
            while (iterateur.hasNext()) {
                T ligne = iterateur.next();
                ecrireLigne(writer, colonnes.stream().map(c -> c.extraire(ligne)).toList());
                if (++compteur % LIGNES_PAR_VIDAGE == 0) {
                    writer.flush();
                }
            }
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("Echec de l'ecriture de l'export CSV.", e);
        }
    }

    /** Surcharge pour une collection deja chargee en memoire. */
    public <T> void ecrire(Collection<T> donnees, List<ColonneCsv<T>> colonnes, OutputStream sortie) {
        ecrire(donnees == null ? Stream.<T>empty() : donnees.stream(), colonnes, sortie);
    }

    private void ecrireLigne(Writer writer, List<String> valeurs) throws IOException {
        for (int i = 0; i < valeurs.size(); i++) {
            if (i > 0) {
                writer.write(SEPARATEUR);
            }
            writer.write(echapper(valeurs.get(i)));
        }
        writer.write(FIN_DE_LIGNE);
    }

    // ---------- Echappement ----------

    /**
     * Protege une valeur selon le RFC 4180 : si elle contient un separateur,
     * un guillemet ou un saut de ligne, elle est entouree de guillemets et ses
     * guillemets internes sont doubles.
     */
    public static String echapper(String valeur) {
        if (valeur == null || valeur.isEmpty()) {
            return "";
        }
        if (!doitEtreProtegee(valeur)) {
            return valeur;
        }
        return '"' + valeur.replace("\"", "\"\"") + '"';
    }

    private static boolean doitEtreProtegee(String valeur) {
        for (char interdit : CARACTERES_A_PROTEGER) {
            if (valeur.indexOf(interdit) >= 0) {
                return true;
            }
        }
        return false;
    }

    // ---------- Nom de fichier ----------

    /**
     * Construit le nom de fichier impose : {@code stockflow_<module>_AAAAMMJJ_HHmm.csv}.
     * Exemple : {@code stockflow_produits_20261119_1545.csv}
     */
    public String nomFichier(String module) {
        return nomFichier(module, LocalDateTime.now());
    }

    /** Variante horodatee explicitement, pour pouvoir etre testee. */
    public String nomFichier(String module, LocalDateTime horodatage) {
        return "stockflow_" + normaliserModule(module) + "_"
                + HORODATAGE_FICHIER.format(horodatage) + ".csv";
    }

    /** Un nom de module ne doit jamais pouvoir casser l'en-tete HTTP. */
    private String normaliserModule(String module) {
        if (module == null || module.isBlank()) {
            return "export";
        }
        String nettoye = module.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        nettoye = nettoye.replaceAll("^_+|_+$", "");
        return nettoye.isEmpty() ? "export" : nettoye;
    }

    /** Valeur prete a poser dans l'en-tete HTTP Content-Disposition. */
    public String enteteContentDisposition(String nomFichier) {
        return "attachment; filename=\"" + nomFichier + "\"";
    }

    /** Type de contenu a renvoyer avec un export CSV. */
    public String typeContenu() {
        return "text/csv; charset=UTF-8";
    }
}
