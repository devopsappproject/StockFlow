package ma.isga.stockflow.service;

import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MouvementStockService {
    private final ProduitRepository produits;
    private final MouvementStockRepository mouvements;

    public MouvementStockService(ProduitRepository produits, MouvementStockRepository mouvements) {
        this.produits = produits;
        this.mouvements = mouvements;
    }

    @Transactional
    public void enregistrer(Long produitId, int quantite, String motif, String utilisateur) {
        if (quantite <= 0) throw new MetierException("La quantité doit être strictement positive.");
        if (motif.length() > 500) throw new MetierException("Le motif est limité à 500 caractères.");
        var produit = produits.verrouiller(produitId)
                .orElseThrow(() -> new MetierException("Produit introuvable."));
        if (produit.isArchive()) throw new MetierException("Ce produit est archivé.");
        int nouveauStock;
        try {
            nouveauStock = Math.addExact(produit.getStockActuel(), quantite);
        } catch (ArithmeticException e) {
            throw new MetierException("La quantité dépasse la capacité du stock.");
        }
        produit.setStockActuel(nouveauStock);
        mouvements.save(new MouvementStock(produit, quantite, "ENTREE", motif.trim(), utilisateur));
    }
}
