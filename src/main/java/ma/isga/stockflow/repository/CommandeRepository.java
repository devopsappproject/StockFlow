package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Commande;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CommandeRepository extends JpaRepository<Commande, Long> {
    java.util.List<Commande> findByFournisseurId(Long id);

    boolean existsByFournisseurIdAndStatutIn(
            Long id, java.util.Collection<ma.isga.stockflow.model.StatutCommande> statuts);
}
