package ma.isga.stockflow.service;

import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class CommandeService {

    private final CommandeRepository commandes;

    public CommandeService(CommandeRepository commandes) {
        this.commandes = commandes;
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
}