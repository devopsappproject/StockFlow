package ma.isga.stockflow.service;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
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

    public AlerteStockService(AlerteStockRepository alertes, ExportCsvService exportCsv) {
        this.alertes = alertes;
        this.exportCsv = exportCsv;
    }

    @Transactional
    public void verifier(Produit produit) {
        if (produit == null || produit.getId() == null) {
            return;
        }
        var existante = alertes.findByProduitIdAndResolueFalse(produit.getId());
        if (produit.estSousSeuil()) {
            String message = message(produit);
            if (existante.isPresent()) {
                existante.get().actualiser(produit.getStockActuel(), produit.getSeuil(), message);
            } else {
                alertes.save(new AlerteStock(produit, produit.getStockActuel(), produit.getSeuil(), message));
            }
        } else {
            existante.ifPresent(AlerteStock::resoudre);
        }
    }

    public List<AlerteStock> alertesNonResolues(Long produitId) {
        return alertes.findByProduitIdAndResolueFalseOrderByDateCreationDesc(produitId);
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
