package ma.isga.stockflow.config;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.repository.UtilisateurRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;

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

    /**
     * Jeu de donnees de demonstration (fournisseurs + produits), utile pour la
     * validation manuelle de la consultation des produits.
     *
     * Actif uniquement si {@code stockflow.donnees-demo=true} et si le catalogue
     * est vide : aucune donnee existante n'est ecrasee. Desactivable en
     * production via {@code STOCKFLOW_DONNEES_DEMO=false}.
     */
    @Bean
    @ConditionalOnProperty(name = "stockflow.donnees-demo", havingValue = "true")
    ApplicationRunner creerDonneesDemo(FournisseurRepository fournisseurs,
                                       ProduitRepository produits) {
        return args -> {
            if (produits.count() > 0) {
                log.info("Catalogue deja alimente : aucune donnee de demonstration ajoutee.");
                return;
            }

            Fournisseur atlas = fournisseurs.save(fournisseur(
                    "Atlas Fournitures", "contact@atlas.ma", "+212 600000001", "Casablanca"));
            Fournisseur nova = fournisseurs.save(fournisseur(
                    "Nova Distribution", "contact@nova.ma", "+212 600000002", "Rabat"));

            produits.save(produit("REF-001", "Clavier mecanique", "349.90", 42, 10, atlas));
            produits.save(produit("REF-002", "Souris optique", "99.00", 5, 10, atlas));
            produits.save(produit("REF-003", "Ecran 27 pouces", "1899.00", 12, 5, nova));
            produits.save(produit("REF-004", "Casque audio", "249.50", 3, 3, nova));
            produits.save(produit("REF-005", "Webcam HD", "459.00", 18, 6, atlas));
            produits.save(produit("REF-006", "Station d'accueil", "1290.00", 2, 4, nova));
            produits.save(produit("REF-007", "Disque SSD 1 To", "899.00", 27, 8, atlas));
            produits.save(produit("REF-008", "Cable HDMI 2 m", "59.90", 0, 15, nova));

            log.info("Donnees de demonstration produits/fournisseurs creees ({} produits).",
                    produits.count());
        };
    }

    private Fournisseur fournisseur(String nom, String email, String telephone, String adresse) {
        Fournisseur f = new Fournisseur();
        f.setNom(nom);
        f.setEmail(email);
        f.setTelephone(telephone);
        f.setAdresse(adresse);
        return f;
    }

    private Produit produit(String reference, String nom, String prix,
                            int stock, int seuil, Fournisseur fournisseur) {
        return new Produit(reference, nom, new BigDecimal(prix), stock, seuil, fournisseur);
    }
}
