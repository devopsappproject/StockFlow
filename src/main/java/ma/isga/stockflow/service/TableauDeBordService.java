package ma.isga.stockflow.service;

import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.TableauDeBord.Indicateur;
import ma.isga.stockflow.service.TableauDeBord.ProduitVendu;
import ma.isga.stockflow.service.TableauDeBord.StatistiqueVente;
import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Construit les donnees du tableau de bord (SAD-28).
 *
 * <p>Les indicateurs chiffres sont calcules par la base (count, sum). Le
 * classement des produits et les statistiques de marge sont derives d'une
 * seule lecture des sorties de stock sur la periode analysee, agregee en
 * Java : cela evite les fonctions de date propres a chaque SGBD et garde un
 * seul aller-retour vers la base pour deux indicateurs.</p>
 *
 * <p>La marge d'une sortie vaut quantite x (prix de vente - prix d'achat).
 * Tant que le prix d'achat d'un produit n'est pas renseigne il vaut zero, et
 * la marge est alors egale au chiffre d'affaires.</p>
 */
@Service
@Transactional(readOnly = true)
public class TableauDeBordService {

    /** Profondeur d'historique analysee pour les statistiques de vente. */
    public static final int ANNEES_ANALYSEES = 5;

    /** Periode glissante retenue pour le classement des produits vendus. */
    public static final int JOURS_POPULARITE = 90;

    public static final int NB_RUPTURES = 8;
    public static final int NB_POPULAIRES = 5;
    public static final int NB_COMMANDES = 5;
    public static final int NB_MOUVEMENTS = 5;
    public static final int NB_JOURS = 7;
    public static final int NB_MOIS = 6;
    public static final int NB_ANNEES = 3;

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter MOIS = DateTimeFormatter.ofPattern("MM/yyyy");

    private final ProduitRepository produits;
    private final CommandeRepository commandes;
    private final MouvementStockRepository mouvements;
    private final AlerteStockRepository alertes;
    private final ExportCsvService exportCsv;
    private final Clock horloge;

    @org.springframework.beans.factory.annotation.Autowired
    public TableauDeBordService(ProduitRepository produits,
                                CommandeRepository commandes,
                                MouvementStockRepository mouvements,
                                AlerteStockRepository alertes,
                                ExportCsvService exportCsv) {
        this(produits, commandes, mouvements, alertes, exportCsv, Clock.systemDefaultZone());
    }

    /** Constructeur de test : permet de figer la date de reference. */
    public TableauDeBordService(ProduitRepository produits,
                                CommandeRepository commandes,
                                MouvementStockRepository mouvements,
                                AlerteStockRepository alertes,
                                ExportCsvService exportCsv,
                                Clock horloge) {
        this.produits = produits;
        this.commandes = commandes;
        this.mouvements = mouvements;
        this.alertes = alertes;
        this.exportCsv = exportCsv;
        this.horloge = horloge;
    }

    public TableauDeBord construire() {
        ZoneId zone = horloge.getZone();
        LocalDate aujourdhui = LocalDate.now(horloge);
        Instant debutAnalyse = aujourdhui.minusYears(ANNEES_ANALYSEES)
                .withDayOfMonth(1).atStartOfDay(zone).toInstant();

        List<MouvementStock> sorties = mouvements.sortiesDepuis(debutAnalyse);

        List<TableauDeBord.StatistiqueVente> parJour =
                agreger(sorties, zone, Granularite.JOUR, aujourdhui);
        List<TableauDeBord.StatistiqueVente> parMois =
                agreger(sorties, zone, Granularite.MOIS, aujourdhui);
        List<TableauDeBord.StatistiqueVente> parAnnee =
                agreger(sorties, zone, Granularite.ANNEE, aujourdhui);

        return new TableauDeBord(
                produits.countByArchiveFalse(),
                valeurOuZero(produits.valeurTotaleDuStock()),
                commandes.compterEnCours(),
                commandes.countByStatut(ma.isga.stockflow.model.StatutCommande.EN_ATTENTE),
                commandes.countByStatut(ma.isga.stockflow.model.StatutCommande.VALIDEE),
                produits.compterSousSeuil(),
                produits.produitsAReapprovisionner(PageRequest.of(0, NB_RUPTURES)),
                classementProduits(sorties, aujourdhui, zone),
                commandes.recentes(PageRequest.of(0, NB_COMMANDES)),
                mouvements.derniers(PageRequest.of(0, NB_MOUVEMENTS)),
                parJour,
                parMois,
                parAnnee,
                total(sorties),
                List.of(serie("jour", "Par jour", parJour),
                        serie("mois", "Par mois", parMois),
                        serie("annee", "Par annee", parAnnee)));
    }

    // ---------- Graphique ----------

    /**
     * Transforme une serie de statistiques en barres pretes a afficher.
     *
     * <p>La hauteur est relative a la plus grande valeur de la serie, chiffre
     * d'affaires et marge confondus, pour que les deux barres d'une meme
     * periode restent comparables. Une marge negative est mesuree sur sa
     * valeur absolue : la vue la colore differemment.</p>
     */
    private TableauDeBord.Serie serie(String cle, String titre,
                                      List<TableauDeBord.StatistiqueVente> stats) {
        BigDecimal max = BigDecimal.ZERO;
        for (TableauDeBord.StatistiqueVente s : stats) {
            max = max.max(s.chiffreAffaires().abs()).max(s.marge().abs());
        }

        List<TableauDeBord.Barre> barres = new ArrayList<>();
        BigDecimal totalCa = BigDecimal.ZERO;
        BigDecimal totalMarge = BigDecimal.ZERO;
        for (TableauDeBord.StatistiqueVente s : stats) {
            barres.add(new TableauDeBord.Barre(
                    s.libelle(), s.quantite(), s.chiffreAffaires(), s.marge(),
                    pourcentage(s.chiffreAffaires(), max),
                    pourcentage(s.marge(), max)));
            totalCa = totalCa.add(s.chiffreAffaires());
            totalMarge = totalMarge.add(s.marge());
        }
        return new TableauDeBord.Serie(cle, titre, List.copyOf(barres), totalCa, totalMarge);
    }

    /** Hauteur en pourcentage, bornee a 100 et jamais negative. */
    private int pourcentage(BigDecimal valeur, BigDecimal max) {
        if (valeur == null || max == null || max.signum() == 0) {
            return 0;
        }
        int pourcent = valeur.abs().multiply(BigDecimal.valueOf(100))
                .divide(max, 0, java.math.RoundingMode.HALF_UP).intValue();
        return Math.min(100, Math.max(0, pourcent));
    }

    // ---------- Produits les plus vendus ----------

    private List<ProduitVendu> classementProduits(List<MouvementStock> sorties,
                                                  LocalDate aujourdhui, ZoneId zone) {
        Instant depuis = aujourdhui.minusDays(JOURS_POPULARITE).atStartOfDay(zone).toInstant();

        Map<Long, ProduitVendu> parProduit = new LinkedHashMap<>();
        for (MouvementStock mouvement : sorties) {
            if (mouvement.getDate().isBefore(depuis)) {
                continue;
            }
            Produit produit = mouvement.getProduit();
            if (produit == null) {
                continue;
            }
            long quantite = quantiteSortie(mouvement);
            ProduitVendu cumul = parProduit.get(produit.getId());
            if (cumul == null) {
                parProduit.put(produit.getId(), new ProduitVendu(produit, quantite,
                        chiffreAffaires(produit, quantite), marge(produit, quantite)));
            } else {
                parProduit.put(produit.getId(), new ProduitVendu(produit,
                        cumul.quantite() + quantite,
                        cumul.chiffreAffaires().add(chiffreAffaires(produit, quantite)),
                        cumul.marge().add(marge(produit, quantite))));
            }
        }

        return parProduit.values().stream()
                .sorted(Comparator.comparingLong(ProduitVendu::quantite).reversed()
                        .thenComparing(v -> v.produit().getNom()))
                .limit(NB_POPULAIRES)
                .toList();
    }

    // ---------- Statistiques de marge ----------

    private enum Granularite { JOUR, MOIS, ANNEE }

    /**
     * Agrege les sorties par jour, mois ou annee, en conservant les periodes
     * sans vente : un trou dans le graphique est une information, pas un vide.
     */
    private List<StatistiqueVente> agreger(List<MouvementStock> sorties, ZoneId zone,
                                           Granularite granularite, LocalDate aujourdhui) {
        Map<String, StatistiqueVente> parPeriode = new LinkedHashMap<>();
        for (String libelle : periodes(granularite, aujourdhui)) {
            parPeriode.put(libelle, StatistiqueVente.vide(libelle));
        }

        for (MouvementStock mouvement : sorties) {
            Produit produit = mouvement.getProduit();
            if (produit == null) {
                continue;
            }
            String libelle = libelle(granularite, LocalDateTime.ofInstant(mouvement.getDate(), zone).toLocalDate());
            StatistiqueVente courant = parPeriode.get(libelle);
            if (courant == null) {
                continue; // hors de la fenetre affichee
            }
            long quantite = quantiteSortie(mouvement);
            parPeriode.put(libelle, courant.plus(quantite,
                    chiffreAffaires(produit, quantite), marge(produit, quantite)));
        }
        return List.copyOf(parPeriode.values());
    }

    private List<String> periodes(Granularite granularite, LocalDate aujourdhui) {
        List<String> libelles = new ArrayList<>();
        switch (granularite) {
            case JOUR -> {
                for (int i = NB_JOURS - 1; i >= 0; i--) {
                    libelles.add(JOUR.format(aujourdhui.minusDays(i)));
                }
            }
            case MOIS -> {
                for (int i = NB_MOIS - 1; i >= 0; i--) {
                    libelles.add(MOIS.format(aujourdhui.minusMonths(i)));
                }
            }
            case ANNEE -> {
                for (int i = NB_ANNEES - 1; i >= 0; i--) {
                    libelles.add(String.valueOf(aujourdhui.minusYears(i).getYear()));
                }
            }
        }
        return libelles;
    }

    private String libelle(Granularite granularite, LocalDate date) {
        return switch (granularite) {
            case JOUR -> JOUR.format(date);
            case MOIS -> MOIS.format(date);
            case ANNEE -> String.valueOf(date.getYear());
        };
    }

    private StatistiqueVente total(List<MouvementStock> sorties) {
        StatistiqueVente cumul = StatistiqueVente.vide("Periode analysee");
        for (MouvementStock mouvement : sorties) {
            Produit produit = mouvement.getProduit();
            if (produit == null) {
                continue;
            }
            long quantite = quantiteSortie(mouvement);
            cumul = cumul.plus(quantite, chiffreAffaires(produit, quantite), marge(produit, quantite));
        }
        return cumul;
    }

    // ---------- Calculs unitaires ----------

    /** Une sortie est stockee avec une quantite negative : on la ramene au positif. */
    private long quantiteSortie(MouvementStock mouvement) {
        return Math.abs((long) mouvement.getQuantite());
    }

    private BigDecimal chiffreAffaires(Produit produit, long quantite) {
        BigDecimal prix = produit.getPrix() == null ? BigDecimal.ZERO : produit.getPrix();
        return prix.multiply(BigDecimal.valueOf(quantite));
    }

    private BigDecimal marge(Produit produit, long quantite) {
        return produit.margeUnitaire().multiply(BigDecimal.valueOf(quantite));
    }

    private BigDecimal valeurOuZero(BigDecimal valeur) {
        return valeur == null ? BigDecimal.ZERO : valeur;
    }

    // ---------- Export des indicateurs (SAD-45 / US-37) ----------

    /** Libelle de la ligne qui porte la date et l'heure de generation. */
    public static final String LIBELLE_GENERATION = "Date de generation";

    /**
     * Colonnes de l'export : un indicateur par ligne, sa valeur en face.
     *
     * <p>Les valeurs sont deja formatees par {@link #indicateurs()} : une
     * colonne unique ne peut pas appliquer a la fois le format des entiers et
     * celui des montants.</p>
     */
    public static final List<ColonneCsv<Indicateur>> COLONNES_EXPORT = List.of(
            ColonneCsv.de("Indicateur", Indicateur::libelle),
            ColonneCsv.de("Valeur", Indicateur::valeur));

    /**
     * Les indicateurs du tableau de bord, prets a exporter.
     *
     * <p>La premiere ligne porte la date et l'heure de generation, exigees
     * par le ticket : le nom du fichier est horodate, mais un releve recopie
     * dans un rapport doit rester datable sans son nom de fichier.</p>
     *
     * <p>Les quatre indicateurs suivants sont ceux des criteres
     * d'acceptation, dans leur ordre : nombre de produits, valeur totale du
     * stock, nombre d'alertes actives, nombre de commandes en cours. Ce sont
     * exactement les chiffres affiches en haut du tableau de bord, lus au
     * meme instant.</p>
     */
    public List<Indicateur> indicateurs() {
        return List.of(
                new Indicateur(LIBELLE_GENERATION, FormatCsv.date(LocalDateTime.now(horloge))),
                new Indicateur("Nombre de produits", String.valueOf(produits.countByArchiveFalse())),
                new Indicateur("Valeur totale du stock",
                        FormatCsv.montant(valeurOuZero(produits.valeurTotaleDuStock()))),
                new Indicateur("Nombre d'alertes actives", String.valueOf(alertes.countByResolueFalse())),
                new Indicateur("Nombre de commandes en cours", String.valueOf(commandes.compterEnCours())));
    }

    /** Ecrit l'export dans le flux fourni, via le service generique (SAD-37). */
    public void ecrireCsv(List<Indicateur> lignes, OutputStream sortie) {
        exportCsv.ecrire(lignes, COLONNES_EXPORT, sortie);
    }
}
