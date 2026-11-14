package ma.isga.stockflow.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import ma.isga.stockflow.dto.ChangementMotDePasseForm;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.PolitiqueMotDePasse;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;

/**
 * Connexion, deconnexion et changement de mot de passe (US-02, US-03, US-04).
 */
@Controller
public class AuthController {

    private final UtilisateurService service;

    public AuthController(UtilisateurService service) {
        this.service = service;
    }

    @GetMapping("/login")
    public String login(@RequestParam(required = false) String erreur,
                        @RequestParam(required = false) String deconnexion,
                        @RequestParam(required = false) String expiree,
                        @RequestParam(name = "motdepasse", required = false) String motDePasseChange,
                        @RequestParam(name = "u", required = false) String email,
                        Model model) {

        if (erreur != null) {
            model.addAttribute("messageErreur", messageErreur(erreur));
        }
        if (motDePasseChange != null) {
            model.addAttribute("messageSucces",
                    "Mot de passe modifie. Connectez-vous avec votre nouveau mot de passe.");
        }
        if (deconnexion != null) {
            model.addAttribute("messageInfo", "Vous avez ete deconnecte.");
        }
        if (expiree != null) {
            model.addAttribute("messageInfo",
                    "Votre session a expire apres 30 minutes d'inactivite. Veuillez vous reconnecter.");
        }
        model.addAttribute("email", email == null ? "" : email);
        return "auth/login";
    }

    private String messageErreur(String code) {
        return switch (code) {
            // Message volontairement generique : on ne dit pas lequel est faux (US-02).
            case "invalide" -> "Identifiants invalides. Verifiez votre email et votre mot de passe.";
            case "verrouille" -> "Compte temporairement verrouille apres "
                    + Utilisateur.MAX_TENTATIVES + " tentatives echouees. Reessayez dans "
                    + Utilisateur.DUREE_VERROUILLAGE_MINUTES
                    + " minutes ou contactez un administrateur.";
            case "desactive" -> "Ce compte est desactive. Contactez un administrateur.";
            default -> "Connexion impossible.";
        };
    }

    // ---------- Changement de mot de passe (US-04) ----------

    @GetMapping("/changer-mot-de-passe")
    public String formulaireChangement(Model model, Authentication auth) {
        preparerModele(model, auth);
        model.addAttribute("form", new ChangementMotDePasseForm());
        return "auth/changer-mot-de-passe";
    }

    @PostMapping("/changer-mot-de-passe")
    public String changer(@Valid @ModelAttribute("form") ChangementMotDePasseForm form,
                          BindingResult binding,
                          Authentication auth,
                          Model model,
                          HttpServletRequest request,
                          HttpServletResponse response) {

        preparerModele(model, auth);

        if (binding.hasErrors()) {
            return "auth/changer-mot-de-passe";
        }
        try {
            service.changerMotDePasse(
                    auth.getName(),
                    form.getMotDePasseActuel(),
                    form.getNouveauMotDePasse(),
                    form.getConfirmation());
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "auth/changer-mot-de-passe";
        }

        // Le mot de passe a change : on force une reconnexion propre.
        //
        // Il ne suffit pas de vider le SecurityContextHolder : la session HTTP et
        // son cookie JSESSIONID survivraient, et la requete suivante serait vue
        // comme une session invalide -> redirection vers /login?expiree, avec un
        // message d'expiration trompeur. On fait donc une vraie deconnexion :
        // invalidation de la session puis suppression du cookie.
        new SecurityContextLogoutHandler().logout(request, response, auth);
        new CookieClearingLogoutHandler("JSESSIONID").logout(request, response, auth);

        return "redirect:/login?motdepasse";
    }

    private void preparerModele(Model model, Authentication auth) {
        boolean impose = service.parEmail(auth.getName())
                .map(Utilisateur::isDoitChangerMotDePasse)
                .orElse(false);
        model.addAttribute("changementImpose", impose);
        model.addAttribute("politique", PolitiqueMotDePasse.DESCRIPTION);
    }

    // ---------- Acces refuse (US-05) ----------

    @GetMapping("/acces-refuse")
    @ResponseStatus(org.springframework.http.HttpStatus.FORBIDDEN)
    public String accesRefuse() {
        return "erreurs/403";
    }
}
