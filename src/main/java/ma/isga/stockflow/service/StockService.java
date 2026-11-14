package ma.isga.stockflow.service;
import ma.isga.stockflow.model.*;
import ma.isga.stockflow.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class StockService {
    private final ProduitRepository produits;
    private final MouvementRepository mouvements;
    public StockService(ProduitRepository produits, MouvementRepository mouvements) {
        this.produits = produits; this.mouvements = mouvements;
    }
    @Transactional
    public void enregistrer(Long produitId, long quantite, String type, String motif, String utilisateur) {
        if (!"ENTREE".equals(type) && !"AJUSTEMENT".equals(type)) throw new MetierException("Type invalide.");
        if (quantite < 0 || ("ENTREE".equals(type) && quantite == 0)) throw new MetierException("Quantite invalide.");
        if ("AJUSTEMENT".equals(type) && (motif == null || motif.isBlank())) throw new MetierException("Le motif est obligatoire.");
        if (motif != null && motif.length() > 500) throw new MetierException("Motif trop long.");
        if (utilisateur == null || utilisateur.isBlank()) throw new MetierException("Utilisateur obligatoire.");
        Produit p = produits.verrouiller(produitId).orElseThrow(() -> new MetierException("Produit introuvable."));
        long nouveau;
        try { nouveau = "ENTREE".equals(type) ? Math.addExact(p.getStock(), quantite) : quantite; }
        catch (ArithmeticException e) { throw new MetierException("Quantite trop grande."); }
        Mouvement m = new Mouvement();
        m.setProduit(p); m.setType(type); m.setQuantite(nouveau - p.getStock());
        m.setMotif(motif); m.setUtilisateur(utilisateur);
        p.setStock(nouveau); mouvements.save(m);
    }
}
