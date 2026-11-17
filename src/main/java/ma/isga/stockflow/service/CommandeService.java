package ma.isga.stockflow.service;

import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.dto.ProduitOption;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class CommandeService {

    private final CommandeRepository commandes;
    private final FournisseurRepository fournisseurs;
    private final ProduitRepository produits;

    public CommandeService(CommandeRepository commandes,
                           FournisseurRepository fournisseurs,
                           ProduitRepository produits) {
        this.commandes = commandes;
        this.fournisseurs = fournisseurs;
        this.produits = produits;
    }

    public List<Commande> filtrer(StatutCommande statut, Long fournisseurId,
                                  LocalDate debut, LocalDate fin) {
        Sort tri = Sort.by(Sort.Direction.DESC, "dateCommande").and(Sort.by(Sort.Direction.DESC, "id"));
        return commandes.filtrer(statut, fournisseurId, debut, fin, tri);
    }

    public Commande detail(Long id) {
        return commandes.findDetailById(id)
                .orElseThrow(() -> new MetierException("Commande introuvable."));
    }

    public List<Fournisseur> fournisseursActifs() {
        return fournisseurs.findByArchiveFalseOrderByNomAsc();
    }

    public List<ProduitOption> produitsProposables(Long fournisseurId) {
        if (fournisseurId == null) {
            return List.of();
        }
        return produits.findByFournisseurIdAndArchiveFalseOrderByNomAsc(fournisseurId).stream()
                .map(p -> new ProduitOption(p.getId(), p.getReference(), p.getNom(), p.getPrix()))
                .toList();
    }

    @Transactional
    public Commande creer(CommandeForm form) {
        Fournisseur fournisseur = fournisseurs.findById(form.getFournisseurId())
                .filter(f -> !f.isArchive())
                .orElseThrow(() -> new MetierException("Fournisseur introuvable ou archive."));

        List<LigneCommandeForm> lignesForm = form.getLignes() == null ? List.of() : form.getLignes();
        List<LigneCommandeForm> lignesRenseignees = lignesForm.stream()
                .filter(ligne -> ligne != null && !ligne.estVide())
                .toList();

        if (lignesRenseignees.isEmpty()) {
            throw new MetierException("Au moins une ligne est obligatoire.");
        }

        Commande commande = new Commande();
        commande.setNumero(genererNumero());
        commande.setFournisseur(fournisseur);
        commande.setDateCommande(LocalDate.now());
        commande.setStatut(StatutCommande.EN_ATTENTE);

        for (LigneCommandeForm ligne : lignesRenseignees) {
            Produit produit = produits.findByIdAndFournisseurIdAndArchiveFalse(
                            ligne.getProduitId(), fournisseur.getId())
                    .orElseThrow(() -> new MetierException(
                            "Le produit selectionne n'est pas proposable pour ce fournisseur."));
            commande.ajouterLigne(produit, ligne.getQuantite(), ligne.getPrixUnitaire());
        }

        commande.recalculerMontant();
        return commandes.saveAndFlush(commande);
    }

    private String genererNumero() {
        String prefixe = "CMD-" + LocalDate.now().getYear() + "-";
        long rang = commandes.count() + 1;
        String numero;
        do {
            numero = prefixe + "%04d".formatted(rang++);
        } while (commandes.existsByNumero(numero));
        return numero;
    }
}
