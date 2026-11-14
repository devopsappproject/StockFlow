package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UtilisateurRepository extends JpaRepository<Utilisateur, Long> {

    Optional<Utilisateur> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<Utilisateur> findAllByOrderByNomAsc();

    long countByActifTrue();

    long countByRole(Role role);

    /** Recherche simple par nom ou email (critere "recherche" des US). */
    List<Utilisateur> findByNomContainingIgnoreCaseOrEmailContainingIgnoreCaseOrderByNomAsc(
            String nom, String email);
}
