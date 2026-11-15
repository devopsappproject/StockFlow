package ma.isga.stockflow.service;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Mouvement;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import ma.isga.stockflow.repository.MouvementRepository;
import ma.isga.stockflow.repository.ProduitRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockService {
    private final ProduitRepository produits;
    private final MouvementRepository mouvements;
    private final AlerteStockRepository alertes;

    public StockService(
            ProduitRepository produits,
            MouvementRepository mouvements,
            AlerteStockRepository alertes) {
        this.produits = produits;
        this.mouvements = mouvements;
        this.alertes = alertes;
    }

    @Transactional
    public void enregistrer(
            Long produitId, long quantite, String type, String motif, String utilisateur) {
        valider(quantite, type, motif, utilisateur);
        // Le verrou couvre le stock, son historique et le controle du seuil.
        Produit produit =
                produits.verrouiller(produitId)
                        .orElseThrow(() -> new MetierException("Produit introuvable."));
        long nouveauStock = calculerStock(produit.getStock(), quantite, type);

        Mouvement mouvement = new Mouvement();
        mouvement.setProduit(produit);
        mouvement.setType(type);
        mouvement.setQuantite(nouveauStock - produit.getStock());
        mouvement.setMotif(motif);
        mouvement.setUtilisateur(utilisateur);
        produit.setStock(nouveauStock);
        mouvements.save(mouvement);

        if ("SORTIE".equals(type)) verifierSeuil(produit);
    }

    private void valider(long quantite, String type, String motif, String utilisateur) {
        if (!"ENTREE".equals(type) && !"SORTIE".equals(type) && !"AJUSTEMENT".equals(type))
            throw new MetierException("Type invalide.");
        if (quantite < 0 || (!"AJUSTEMENT".equals(type) && quantite == 0))
            throw new MetierException("Quantite invalide.");
        if ("AJUSTEMENT".equals(type) && (motif == null || motif.isBlank()))
            throw new MetierException("Le motif est obligatoire.");
        if (motif != null && motif.length() > 500) throw new MetierException("Motif trop long.");
        if (utilisateur == null || utilisateur.isBlank())
            throw new MetierException("Utilisateur obligatoire.");
    }

    private long calculerStock(long stock, long quantite, String type) {
        if ("SORTIE".equals(type)) {
            if (quantite > stock) throw new MetierException("Stock insuffisant.");
            return stock - quantite;
        }
        if ("AJUSTEMENT".equals(type)) return quantite;
        try {
            return Math.addExact(stock, quantite);
        } catch (ArithmeticException e) {
            throw new MetierException("Quantite trop grande.");
        }
    }

    private void verifierSeuil(Produit produit) {
        if (produit.getStock() <= produit.getSeuilAlerte()
                && !alertes.existsByProduitIdAndResolueFalse(produit.getId())) {
            alertes.save(new AlerteStock(produit));
        }
    }
}
