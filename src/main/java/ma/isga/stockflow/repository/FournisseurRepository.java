package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Fournisseur;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FournisseurRepository extends JpaRepository<Fournisseur, Long> {
    List<Fournisseur> findByNomContainingIgnoreCase(String nom, Sort tri);

    /** Unicite du nom, sans tenir compte de la casse (regle du catalogue). */
    boolean existsByNomIgnoreCase(String nom);

    /** Fournisseurs actifs proposes dans les formulaires de produits et de commandes. */
    List<Fournisseur> findByArchiveFalseOrderByNomAsc();
}
