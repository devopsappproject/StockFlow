package ma.isga.stockflow.service;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;

import java.io.OutputStream;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class AlerteStockService {

    private final AlerteStockRepository alertes;
    private final ExportCsvService exportCsv;
    private final ProduitRepository produits;

    public AlerteStockService(AlerteStockRepository alertes, ExportCsvService exportCsv,
                              ProduitRepository produits) {
        this.alertes = alertes;
        this.exportCsv = exportCsv;
        this.produits = produits;
    }

    /**
     * Met l'alerte d'un produit en accord avec son etat (US-24, SAD-48).
     *
     * <p>A appeler apres toute operation susceptible de changer le stock, le
     * seuil ou l'archivage d'un produit. La methode est idempotente : elle
     * peut etre appelee plusieurs fois de suite sans creer de doublon.</p>
     *
     * <p>Un produit archive ne porte jamais d'alerte active : il est sorti du
     * catalogue, le reapprovisionner n'a plus de sens. Son alerte est donc
     * resolue, quel que soit son stock.</p>
     */
    @Transactional
    public void verifier(Produit produit) {
        if (produit == null || produit.getId() == null) {
            return;
        }
        List<AlerteStock> existantes = alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId());

        if (produit.isArchive() || !produit.estSousSeuil()) {
            existantes.forEach(AlerteStock::resoudre);
            return;
        }

        String message = message(produit);
        if (existantes.isEmpty()) {
            alertes.save(new AlerteStock(produit, produit.getStockActuel(), produit.getSeuil(), message));
            return;
        }

        existantes.get(0).actualiser(produit.getStockActuel(), produit.getSeuil(), message);
        existantes.stream().skip(1).forEach(AlerteStock::resoudre);
    }

    public List<AlerteStock> alertesNonResolues(Long produitId) {
        return alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produitId);
    }

    // ---------- Reconciliation (SAD-48) ----------

    /**
     * Bilan d'une reconciliation.
     *
     * @param levees   alertes creees pour des produits qui n'en avaient pas
     * @param resolues alertes fermees car devenues sans objet
     */
    public record Bilan(int levees, int resolues) {

        public boolean estVide() {
            return levees == 0 && resolues == 0;
        }
    }

    /**
     * Remet la table des alertes en accord avec l'etat reel du catalogue.
     *
     * <p>Les appels a {@link #verifier(Produit)} ne couvrent que les produits
     * qui passent entre les mains de l'application. Un produit deja sous son
     * seuil avant la mise en service du module, ou insere directement en base,
     * n'a aucune alerte : c'est le cas corrige par SAD-48.</p>
     *
     * <p>La reconciliation est un filet de securite, pas un remplacement des
     * appels evenementiels : elle rattrape l'existant au demarrage, mais c'est
     * bien {@code verifier} qui maintient la coherence au fil de l'eau.</p>
     *
     * <p>Elle est idempotente : relancee sur une base deja coherente, elle ne
     * change rien et renvoie un bilan vide.</p>
     */
    @Transactional
    public Bilan reconcilier() {
        int levees = 0;
        int resolues = 0;

        // 1. Tout produit actif sous son seuil doit porter une alerte.
        for (Produit produit : produits.produitsAReapprovisionner(Pageable.unpaged())) {
            List<AlerteStock> existantes = alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produit.getId());
            if (existantes.isEmpty()) {
                alertes.save(new AlerteStock(produit, produit.getStockActuel(),
                        produit.getSeuil(), message(produit)));
                levees++;
            } else if (existantes.size() > 1) {
                existantes.stream().skip(1).forEach(AlerteStock::resoudre);
                resolues += existantes.size() - 1;
            }
        }

        // 2. Une alerte dont le produit est remonte au-dessus du seuil, a ete
        //    archive ou a disparu n'a plus d'objet.
        for (AlerteStock alerte : alertes.findByResolueFalse()) {
            Produit produit = alerte.getProduit();
            if (produit == null || produit.isArchive() || !produit.estSousSeuil()) {
                alerte.resoudre();
                resolues++;
            }
        }

        return new Bilan(levees, resolues);
    }

    private String message(Produit produit) {
        return "Produit " + produit.getReference() + " - " + produit.getNom()
                + " : stock actuel " + produit.getStockActuel()
                + ", seuil " + produit.getSeuil() + ".";
    }

    // ---------- Consultation et export (SAD-43 / US-35) ----------

    /** Les trois filtres proposes a l'utilisateur. */
    public enum Filtre {
        ACTIVES(Boolean.FALSE, "actives"),
        RESOLUES(Boolean.TRUE, "resolues"),
        TOUTES(null, "toutes");

        private final Boolean resolue;
        private final String cle;

        Filtre(Boolean resolue, String cle) {
            this.resolue = resolue;
            this.cle = cle;
        }

        public String getCle() { return cle; }

        /** Tolere une valeur absente ou inconnue : on retombe sur les actives. */
        public static Filtre depuis(String valeur) {
            if (valeur == null || valeur.isBlank()) {
                return ACTIVES;
            }
            for (Filtre f : values()) {
                if (f.cle.equalsIgnoreCase(valeur.trim())) {
                    return f;
                }
            }
            return ACTIVES;
        }
    }

    /**
     * Colonnes de l'export, dans l'ordre impose par le ticket SAD-43.
     *
     * <p>Le stock et le seuil sont ceux enregistres au declenchement de
     * l'alerte, pas les valeurs actuelles du produit : c'est ce qui permet de
     * comprendre apres coup pourquoi l'alerte a ete levee.</p>
     */
    public static final List<ColonneCsv<AlerteStock>> COLONNES_EXPORT = List.of(
            ColonneCsv.de("Date d'alerte", a -> FormatCsv.date(a.getDateCreation())),
            ColonneCsv.de("Reference produit",
                    a -> a.getProduit() == null ? "" : FormatCsv.texte(a.getProduit().getReference())),
            ColonneCsv.de("Nom produit",
                    a -> a.getProduit() == null ? "" : FormatCsv.texte(a.getProduit().getNom())),
            ColonneCsv.de("Stock au declenchement", a -> FormatCsv.entier(a.getStockActuel())),
            ColonneCsv.de("Seuil", a -> FormatCsv.entier(a.getSeuil())),
            ColonneCsv.de("Statut", a -> a.isResolue() ? "Resolue" : "Active"),
            ColonneCsv.de("Date de resolution", a -> FormatCsv.date(a.getDateResolution())));

    /** Alertes correspondant au filtre, les plus recentes d'abord. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<AlerteStock> lister(Filtre filtre) {
        return alertes.rechercher(filtre.resolue);
    }

    /** Nombre d'alertes encore actives. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public long nombreActives() {
        return alertes.countByResolueFalse();
    }

    /** Ecrit l'export dans le flux fourni, via le service generique (SAD-37). */
    public void ecrireCsv(List<AlerteStock> lignes, OutputStream sortie) {
        exportCsv.ecrire(lignes, COLONNES_EXPORT, sortie);
    }
}
