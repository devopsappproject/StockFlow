package ma.isga.stockflow.controller;

import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.security.core.Authentication;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Injecte l'utilisateur connecte dans toutes les vues : l'en-tete et la barre
 * laterale affichent son nom, ses initiales et son role sans que chaque
 * controleur ait a le faire.
 */
@ControllerAdvice
public class ControleurGlobal {

    private final UtilisateurService service;

    public ControleurGlobal(UtilisateurService service) {
        this.service = service;
    }

    @ModelAttribute("utilisateurConnecte")
    public Utilisateur utilisateurConnecte(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        return service.parEmail(auth.getName()).orElse(null);
    }
}
