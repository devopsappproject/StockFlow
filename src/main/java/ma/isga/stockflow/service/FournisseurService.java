package ma.isga.stockflow.service;

import ma.isga.stockflow.model.*;
import ma.isga.stockflow.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class FournisseurService {
    private final FournisseurRepository fournisseurs;
    private final CommandeRepository commandes;

    public FournisseurService(FournisseurRepository fournisseurs, CommandeRepository commandes) {
        this.fournisseurs = fournisseurs;
        this.commandes = commandes;
    }

    public Fournisseur obtenir(Long id) {
        return fournisseurs
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    public void modifier(Long id, Fournisseur form) {
        Fournisseur f = obtenir(id);
        f.setNom(form.getNom());
        f.setContact(form.getContact());
        f.setEmail(form.getEmail());
        f.setTelephone(form.getTelephone());
        f.setAdresse(form.getAdresse());
    }

    public void archiver(Long id) {
        Fournisseur f = obtenir(id);
        if (commandes.existsByFournisseurIdAndStatutIn(
                id, java.util.List.of(StatutCommande.EN_ATTENTE, StatutCommande.VALIDEE)))
            throw new MetierException("Ce fournisseur a des commandes en cours.");
        f.setArchive(true);
    }
}
