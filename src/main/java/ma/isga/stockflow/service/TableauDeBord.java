package ma.isga.stockflow.service;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;

import java.math.BigDecimal;
import java.util.List;

/**
 * Donnees affichees par le tableau de bord (SAD-28).
 *
 * <p>Un seul objet immuable porte tout ce dont la vue a besoin : le controleur
 * ne fait que le poser dans le modele, et la page n'appelle aucun service.</p>
 *
 * @param nombreProduits     produits actifs au catalogue
 * @param valeurStock        valeur du stock detenu, au prix de vente
 * @param commandesEnCours   commandes ni livrees ni annulees
 * @param produitsSousSeuil  produits actifs dont le stock a atteint le seuil
 * @param ruptures           produits a reapprovisionner, ruptures en tete
 * @param populaires         produits les plus vendus sur la periode glissante
 * @param commandesRecentes  dernieres commandes passees
 * @param derniersMouvements derniers mouvements de stock
 * @param margeParJour       marge et chiffre d'affaires des derniers jours
 * @param margeParMois       marge et chiffre d'affaires des derniers mois
 * @param margeParAnnee      marge et chiffre d'affaires des dernieres annees
 * @param totalPeriode       cumul sur toute la periode analysee
 */
public record TableauDeBord(
        long nombreProduits,
        BigDecimal valeurStock,
        long commandesEnCours,
        long produitsSousSeuil,
        List<Produit> ruptures,
        List<ProduitVendu> populaires,
        List<Commande> commandesRecentes,
        List<MouvementStock> derniersMouvements,
        List<StatistiqueVente> margeParJour,
        List<StatistiqueVente> margeParMois,
        List<StatistiqueVente> margeParAnnee,
        StatistiqueVente totalPeriode) {

    /** Nombre de produits reellement en rupture seche parmi ceux a reapprovisionner. */
    public long nombreRupturesSeches() {
        return ruptures.stream().filter(Produit::estEnRupture).count();
    }

    public boolean aDesVentes() {
        return totalPeriode != null && totalPeriode.quantite() > 0;
    }

    /**
     * Un produit et ce qu'il a rapporte sur la periode.
     *
     * @param produit          produit concerne
     * @param quantite         unites sorties du stock
     * @param chiffreAffaires  quantite x prix de vente
     * @param marge            quantite x (prix de vente - prix d'achat)
     */
    public record ProduitVendu(Produit produit, long quantite,
                               BigDecimal chiffreAffaires, BigDecimal marge) {

        /** Part de la marge dans le chiffre d'affaires, en pourcentage. */
        public BigDecimal tauxDeMarge() {
            if (chiffreAffaires == null || chiffreAffaires.signum() == 0) {
                return BigDecimal.ZERO;
            }
            return marge.multiply(BigDecimal.valueOf(100))
                    .divide(chiffreAffaires, 1, java.math.RoundingMode.HALF_UP);
        }
    }

    /**
     * Agregat de ventes sur une periode (un jour, un mois ou une annee).
     *
     * @param libelle         periode telle qu'affichee, ex. "20/11/2026"
     * @param quantite        unites vendues
     * @param chiffreAffaires total encaisse au prix de vente
     * @param marge           total moins le prix d'achat des unites vendues
     */
    public record StatistiqueVente(String libelle, long quantite,
                                   BigDecimal chiffreAffaires, BigDecimal marge) {

        public static StatistiqueVente vide(String libelle) {
            return new StatistiqueVente(libelle, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        }

        public StatistiqueVente plus(long q, BigDecimal ca, BigDecimal m) {
            return new StatistiqueVente(libelle, quantite + q,
                    chiffreAffaires.add(ca), marge.add(m));
        }

        /** Part de la marge dans le chiffre d'affaires, en pourcentage. */
        public BigDecimal tauxDeMarge() {
            if (chiffreAffaires == null || chiffreAffaires.signum() == 0) {
                return BigDecimal.ZERO;
            }
            return marge.multiply(BigDecimal.valueOf(100))
                    .divide(chiffreAffaires, 1, java.math.RoundingMode.HALF_UP);
        }
    }
}
