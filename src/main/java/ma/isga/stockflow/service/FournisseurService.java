package ma.isga.stockflow.service;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.FournisseurRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regles metier de l'annuaire des fournisseurs (catalogue).
 *
 * <p>Le nom est unique sans tenir compte de la casse : deux fiches
 * "Atlas" et "atlas" designent le meme fournisseur. Le controle applicatif
 * fournit un message lisible et protege aussi bien la creation que les
 * donnees deja presentes en base (aucune contrainte case-sensitive ne peut
 * garantir cette regle).</p>
 */
@Service
@Transactional(readOnly = true)
public class FournisseurService {

    private final FournisseurRepository repository;

    public FournisseurService(FournisseurRepository repository) {
        this.repository = repository;
    }

    /** Cree un fournisseur apres avoir verifie le nom obligatoire et son unicite. */
    @Transactional
    public Fournisseur creer(Fournisseur fournisseur) {
        String nom = fournisseur.getNom();
        if (nom == null || nom.isBlank()) {
            throw new MetierException("Le nom du fournisseur est obligatoire.");
        }
        if (repository.existsByNomIgnoreCase(nom)) {
            throw new MetierException("Le fournisseur " + nom + " existe deja.");
        }
        fournisseur.setNom(nom);
        return repository.saveAndFlush(fournisseur);
    }
}
