package ma.isga.stockflow;

import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests du service generique d'export CSV (SAD-37 / TECH-08).
 * Chaque test correspond a un critere d'acceptation du ticket.
 */
@Tag("integration")
@SpringBootTest
class ExportCsvServiceTest {

    @Autowired private ExportCsvService service;

    /** Entite minimale, pour ne dependre d'aucun modele metier. */
    private record Ligne(String nom, BigDecimal prix, int quantite) {}

    private final List<ColonneCsv<Ligne>> colonnes = List.of(
            ColonneCsv.de("Nom", Ligne::nom),
            ColonneCsv.de("Prix", l -> FormatCsv.montant(l.prix())),
            ColonneCsv.de("Quantite", l -> FormatCsv.entier(l.quantite())));

    private String exporter(List<Ligne> lignes) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        service.ecrire(lignes, colonnes, sortie);
        return sortie.toString(StandardCharsets.UTF_8);
    }

    // ---------- Structure du fichier ----------

    @Test
    @DisplayName("Le fichier commence par un BOM UTF-8 pour s'ouvrir correctement dans Excel")
    void bomPresent() {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        service.ecrire(List.of(new Ligne("Vis", new BigDecimal("1.5"), 3)), colonnes, sortie);

        byte[] octets = sortie.toByteArray();
        assertThat(octets[0]).isEqualTo((byte) 0xEF);
        assertThat(octets[1]).isEqualTo((byte) 0xBB);
        assertThat(octets[2]).isEqualTo((byte) 0xBF);
    }

    @Test
    @DisplayName("Les colonnes sont separees par un point-virgule et les lignes par CRLF")
    void separateurEtFinDeLigne() {
        String csv = exporter(List.of(new Ligne("Vis", new BigDecimal("1.50"), 3)));

        assertThat(csv).contains("Nom;Prix;Quantite\r\n");
        assertThat(csv).contains("Vis;1,50;3\r\n");
    }

    @Test
    @DisplayName("Les accents sont preserves en UTF-8")
    void accentsPreserves() {
        String csv = exporter(List.of(new Ligne("Clé à molette", new BigDecimal("12"), 1)));

        assertThat(csv).contains("Clé à molette");
    }

    @Test
    @DisplayName("Un export sans aucune ligne contient tout de meme les en-tetes")
    void exportVide() {
        String csv = exporter(List.of());

        assertThat(csv).contains("Nom;Prix;Quantite");
        assertThat(csv.lines().count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Un export sans colonne est refuse")
    void colonnesObligatoires() {
        assertThatThrownBy(() -> service.ecrire(List.<Ligne>of(), List.of(), OutputStream.nullOutputStream()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("colonne");
    }

    // ---------- Echappement (critere : separateurs, guillemets, sauts de ligne) ----------

    @Test
    @DisplayName("Une valeur contenant le separateur est entouree de guillemets")
    void echappementSeparateur() {
        assertThat(ExportCsvService.echapper("Vis; 3mm")).isEqualTo("\"Vis; 3mm\"");
    }

    @Test
    @DisplayName("Les guillemets internes sont doubles")
    void echappementGuillemets() {
        assertThat(ExportCsvService.echapper("Vis \"spéciale\"")).isEqualTo("\"Vis \"\"spéciale\"\"\"");
    }

    @Test
    @DisplayName("Une valeur contenant un saut de ligne est entouree de guillemets")
    void echappementSautDeLigne() {
        assertThat(ExportCsvService.echapper("Ligne 1\nLigne 2")).isEqualTo("\"Ligne 1\nLigne 2\"");
        assertThat(ExportCsvService.echapper("Ligne 1\r\nLigne 2")).isEqualTo("\"Ligne 1\r\nLigne 2\"");
    }

    @Test
    @DisplayName("Une valeur ordinaire n'est pas inutilement entouree de guillemets")
    void pasDEchappementInutile() {
        assertThat(ExportCsvService.echapper("Vis 3mm")).isEqualTo("Vis 3mm");
    }

    @Test
    @DisplayName("Une formule est prefixee par une apostrophe pour ne pas etre executee par Excel")
    void injectionFormuleNeutralisee() {
        assertThat(ExportCsvService.echapper("=1+1")).isEqualTo("'=1+1");
        assertThat(ExportCsvService.echapper("+1+1")).isEqualTo("'+1+1");
        assertThat(ExportCsvService.echapper("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(ExportCsvService.echapper("\t=1+1")).isEqualTo("'\t=1+1");
        // Le tiret d'un nombre negatif reste un nombre, pas une formule.
        assertThat(ExportCsvService.echapper("-5,00")).isEqualTo("-5,00");
        assertThat(ExportCsvService.echapper("-1+1")).isEqualTo("'-1+1");
    }

    @Test
    @DisplayName("Une formule contenant des guillemets et un separateur reste correctement echappee")
    void injectionFormuleEtSeparateur() {
        assertThat(ExportCsvService.echapper("=HYPERLINK(\"http://x;a\")"))
                .isEqualTo("\"'=HYPERLINK(\"\"http://x;a\"\")\"");
    }

    @Test
    @DisplayName("Une valeur nulle produit une cellule vide, jamais une exception")
    void valeurNulle() {
        List<ColonneCsv<Ligne>> avecNull = List.of(ColonneCsv.de("Nom", l -> null));
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();

        service.ecrire(List.of(new Ligne("Vis", BigDecimal.ONE, 1)), avecNull, sortie);

        assertThat(sortie.toString(StandardCharsets.UTF_8)).contains("Nom\r\n\r\n");
    }

    @Test
    @DisplayName("Une valeur piegee ne peut pas injecter une colonne supplementaire")
    void injectionImpossible() {
        String csv = exporter(List.of(new Ligne("Vis;FAUX;999", new BigDecimal("1"), 1)));

        String ligne = csv.lines().toList().get(1);
        assertThat(ligne).isEqualTo("\"Vis;FAUX;999\";1,00;1");
    }

    // ---------- Formats (critere : dates JJ/MM/AAAA HH:mm, montants a deux decimales) ----------

    @Test
    @DisplayName("Les montants ont toujours deux decimales avec une virgule decimale")
    void montantDeuxDecimales() {
        assertThat(FormatCsv.montant(new BigDecimal("1"))).isEqualTo("1,00");
        assertThat(FormatCsv.montant(new BigDecimal("1.5"))).isEqualTo("1,50");
        assertThat(FormatCsv.montant(new BigDecimal("1234.567"))).isEqualTo("1234,57");
        assertThat(FormatCsv.montant(null)).isEmpty();
    }

    @Test
    @DisplayName("Les dates suivent le format JJ/MM/AAAA HH:mm")
    void formatDate() {
        assertThat(FormatCsv.date(LocalDateTime.of(2026, 11, 19, 9, 5))).isEqualTo("19/11/2026 09:05");
        assertThat(FormatCsv.date(LocalDate.of(2026, 1, 3))).isEqualTo("03/01/2026 00:00");
        assertThat(FormatCsv.jour(LocalDate.of(2026, 1, 3))).isEqualTo("03/01/2026");
        assertThat(FormatCsv.date((LocalDateTime) null)).isEmpty();
    }

    @Test
    @DisplayName("Un Instant est formate dans le fuseau du serveur")
    void formatInstant() {
        Instant instant = LocalDateTime.of(2026, 11, 19, 15, 45)
                .atZone(ZoneId.systemDefault()).toInstant();

        assertThat(FormatCsv.date(instant)).isEqualTo("19/11/2026 15:45");
    }

    // ---------- Nom de fichier ----------

    @Test
    @DisplayName("Le nom de fichier suit le format stockflow_<module>_AAAAMMJJ_HHmm.csv")
    void nomFichier() {
        String nom = service.nomFichier("produits", LocalDateTime.of(2026, 11, 19, 15, 45));

        assertThat(nom).isEqualTo("stockflow_produits_20261119_1545.csv");
    }

    @Test
    @DisplayName("Un nom de module douteux ne peut pas casser l'en-tete HTTP")
    void nomModuleNormalise() {
        LocalDateTime t = LocalDateTime.of(2026, 11, 19, 15, 45);

        assertThat(service.nomFichier("Mouvements de stock", t))
                .isEqualTo("stockflow_mouvements_de_stock_20261119_1545.csv");
        assertThat(service.nomFichier("../../etc/passwd", t))
                .isEqualTo("stockflow_etc_passwd_20261119_1545.csv");
        assertThat(service.nomFichier("  ", t))
                .isEqualTo("stockflow_export_20261119_1545.csv");
    }

    // ---------- Volumetrie (critere : plus de 50 000 lignes en flux) ----------

    @Test
    @DisplayName("Un export de plus de 50 000 lignes aboutit")
    void grosVolume() {
        Stream<Ligne> flux = IntStream.rangeClosed(1, 60_000)
                .mapToObj(i -> new Ligne("Produit " + i, new BigDecimal(i), i));

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        service.ecrire(flux, colonnes, sortie);

        String csv = sortie.toString(StandardCharsets.UTF_8);
        assertThat(csv.lines().count()).isEqualTo(60_001);
        assertThat(csv).contains("Produit 60000;60000,00;60000");
    }

    @Test
    @DisplayName("Les lignes sont ecrites au fil de l'eau, sans etre toutes chargees en memoire")
    void ecritureEnFlux() {
        AtomicInteger produites = new AtomicInteger();
        AtomicBoolean ecritAvantLaFin = new AtomicBoolean(false);
        int total = 5_000;

        Stream<Ligne> flux = IntStream.rangeClosed(1, total)
                .mapToObj(i -> {
                    produites.incrementAndGet();
                    return new Ligne("Produit " + i, BigDecimal.ONE, i);
                });

        // Flux de sortie qui note si des octets arrivent avant que la source
        // n'ait produit sa derniere ligne : preuve que rien n'est accumule.
        OutputStream observe = new OutputStream() {
            @Override public void write(int b) {
                if (produites.get() < total) {
                    ecritAvantLaFin.set(true);
                }
            }
            @Override public void write(byte[] b, int off, int len) {
                if (produites.get() < total) {
                    ecritAvantLaFin.set(true);
                }
            }
        };

        service.ecrire(flux, colonnes, observe);

        assertThat(ecritAvantLaFin).isTrue();
        assertThat(produites).hasValue(total);
    }

    @Test
    @DisplayName("Le flux source est ferme apres l'export, pour liberer le curseur JDBC")
    void fluxSourceFerme() {
        AtomicBoolean ferme = new AtomicBoolean(false);
        Stream<Ligne> flux = Stream.of(new Ligne("Vis", BigDecimal.ONE, 1))
                .onClose(() -> ferme.set(true));

        service.ecrire(flux, colonnes, OutputStream.nullOutputStream());

        assertThat(ferme).isTrue();
    }

    // ---------- En-tetes HTTP ----------

    @Test
    @DisplayName("Les en-tetes HTTP declarent un telechargement CSV en UTF-8")
    void entetesHttp() {
        assertThat(service.typeContenu()).isEqualTo("text/csv; charset=UTF-8");
        assertThat(service.enteteContentDisposition("stockflow_produits_20261119_1545.csv"))
                .isEqualTo("attachment; filename=\"stockflow_produits_20261119_1545.csv\"");
    }
}
