package ma.isga.stockflow.service;

import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.repository.AlerteStockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class AlerteStockService {

    private final AlerteStockRepository alertes;

    public AlerteStockService(AlerteStockRepository alertes) {
        this.alertes = alertes;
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
}