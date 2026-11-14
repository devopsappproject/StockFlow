package ma.isga.stockflow.config;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.UtilisateurRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Cree le compte administrateur initial au premier demarrage (admin / admin).
 *
 * Le compte est marque "doitChangerMotDePasse" : des la premiere connexion
 * reussie, l'utilisateur est redirige vers le changement de mot de passe et
 * ne peut acceder a aucune autre page avant de l'avoir fait.
 */
@Configuration
public class InitialisationDonnees {

    private static final Logger log = LoggerFactory.getLogger(InitialisationDonnees.class);

    @Bean
    ApplicationRunner creerAdministrateurInitial(UtilisateurRepository repository,
                                                 PasswordEncoder encoder,
                                                 ProprietesAdmin proprietes) {
        return args -> {
            String email = proprietes.getEmail().trim().toLowerCase();

            if (repository.existsByEmailIgnoreCase(email)) {
                log.info("Compte administrateur deja present ({}) : aucune initialisation.", email);
                return;
            }

            Utilisateur admin = new Utilisateur(
                    proprietes.getNom(),
                    email,
                    encoder.encode(proprietes.getPassword()),
                    Role.ADMINISTRATEUR);
            admin.setActif(true);
            admin.setDoitChangerMotDePasse(true);
            repository.save(admin);

            log.warn("Compte administrateur initial cree : identifiant '{}'. "
                    + "Le mot de passe provisoire doit etre change a la premiere connexion.", email);
        };
    }
}
