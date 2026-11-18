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

    private final org.springframework.context.ApplicationEventPublisher evenements;

    @org.springframework.beans.factory.annotation.Autowired
    public MouvementStockService(ProduitRepository produits, MouvementStockRepository mouvements,
                                 org.springframework.context.ApplicationEventPublisher evenements) {
        this.produits = produits;
        this.mouvements = mouvements;
        this.evenements = evenements;
    }

    @Transactional
    public void enregistrer(Long produitId, int quantite, String motif, String utilisateur) {
        enregistrer(produitId, quantite, motif, utilisateur, false);
    }

    @Transactional
    public void sortir(Long produitId, int quantite, String motif, String utilisateur) {
        enregistrer(produitId, quantite, motif, utilisateur, true);
    }

    private void enregistrer(Long produitId, int quantite, String motif, String utilisateur, boolean sortie) {
        if (quantite <= 0) throw new MetierException("La quantité doit être strictement positive.");
        if (motif.length() > 500) throw new MetierException("Le motif est limité à 500 caractères.");
        var produit = produits.verrouiller(produitId)
                .orElseThrow(() -> new MetierException("Produit introuvable."));
        if (produit.isArchive()) throw new MetierException("Ce produit est archivé.");
        int nouveauStock;
        try {
            if (sortie && quantite > produit.getStockActuel())
                throw new MetierException("Stock insuffisant pour cette sortie.");
            nouveauStock = sortie ? produit.getStockActuel() - quantite
                    : Math.addExact(produit.getStockActuel(), quantite);
        } catch (ArithmeticException e) {
            throw new MetierException("La quantité dépasse la capacité du stock.");
        }
        produit.setStockActuel(nouveauStock);
        mouvements.save(new MouvementStock(produit, sortie ? -quantite : quantite, sortie ? "SORTIE" : "ENTREE", motif.trim(), utilisateur));
        if (sortie) {
            evenements.publishEvent(new SeuilStockVerifie(produit.getId(), produit.getStockActuel(),
                    produit.getSeuil(), produit.estSousSeuil()));
        }
    }
}
