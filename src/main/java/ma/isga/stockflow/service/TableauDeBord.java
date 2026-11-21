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
 * @param commandesEnAttente commandes encore modifiables, pas encore envoyees
 * @param commandesValidees  commandes envoyees au fournisseur, en attente de livraison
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
        long commandesEnAttente,
        long commandesValidees,
        long produitsSousSeuil,
        List<Produit> ruptures,
        List<ProduitVendu> populaires,
        List<Commande> commandesRecentes,
        List<MouvementStock> derniersMouvements,
        List<StatistiqueVente> margeParJour,
        List<StatistiqueVente> margeParMois,
        List<StatistiqueVente> margeParAnnee,
        StatistiqueVente totalPeriode,
        List<Serie> series) {

    /** Nombre de produits reellement en rupture seche parmi ceux a reapprovisionner. */
    public long nombreRupturesSeches() {
        return ruptures.stream().filter(Produit::estEnRupture).count();
    }

    public boolean aDesVentes() {
        return totalPeriode != null && totalPeriode.quantite() > 0;
    }

    /**
     * Une serie du graphique : les barres d'une granularite donnee.
     *
     * <p>Les hauteurs sont calculees par le service, en pourcentage de la
     * plus grande valeur de la serie. La vue n'a plus qu'a les poser dans un
     * attribut de style : aucun calcul, aucune bibliotheque de graphiques.</p>
     *
     * @param cle        identifiant court, utilise par les onglets
     * @param titre      libelle de l'onglet
     * @param barres     une barre par periode
     * @param totalCa    chiffre d'affaires cumule de la serie
     * @param totalMarge marge cumulee de la serie
     */
    public record Serie(String cle, String titre, List<Barre> barres,
                        BigDecimal totalCa, BigDecimal totalMarge) {

        public boolean estVide() {
            return barres.stream().allMatch(b -> b.quantite() == 0);
        }
    }

    /**
     * Une barre du graphique.
     *
     * @param libelle         periode, affichee sous la barre
     * @param quantite        unites vendues
     * @param chiffreAffaires total encaisse
     * @param marge           marge degagee, eventuellement negative
     * @param hauteurCa       hauteur de la barre de chiffre d'affaires, en %
     * @param hauteurMarge    hauteur de la barre de marge, en %
     */
    public record Barre(String libelle, long quantite, BigDecimal chiffreAffaires,
                        BigDecimal marge, int hauteurCa, int hauteurMarge) {

        public boolean margeNegative() {
            return marge != null && marge.signum() < 0;
        }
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

    /**
     * Une ligne de l'export des indicateurs (SAD-45 / US-37).
     *
     * <p>L'export est volontairement vertical, un indicateur par ligne,
     * plutot qu'une seule ligne large : c'est la forme attendue d'un releve
     * que l'on recopie dans un rapport, et elle accepte de nouveaux
     * indicateurs sans changer la structure du fichier.</p>
     *
     * @param libelle nom de l'indicateur, tel qu'il doit apparaitre
     * @param valeur  valeur deja formatee pour le CSV
     */
    public record Indicateur(String libelle, String valeur) {
    }
}
