package ma.isga.stockflow.controller;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Page d'accueil du tableau de bord.
 *
 * Sprint 1 : les indicateurs disponibles sont ceux du perimetre
 * Authentification (US-01 a US-05). Les indicateurs de stock arriveront
 * avec les sprints suivants.
 */
@Controller
public class DashboardController {

    private final UtilisateurService service;

    public DashboardController(UtilisateurService service) {
        this.service = service;
    }

    @GetMapping("/")
    public String accueil(Model model) {
        model.addAttribute("pageActive", "dashboard");
        model.addAttribute("nombreUtilisateurs", service.nombreTotal());
        model.addAttribute("nombreActifs", service.nombreActifs());
        model.addAttribute("nombreAdministrateurs", service.nombreParRole(Role.ADMINISTRATEUR));
        model.addAttribute("nombreGestionnaires", service.nombreParRole(Role.GESTIONNAIRE));
        model.addAttribute("derniersComptes", service.lister().stream().limit(5).toList());
        return "dashboard";
    }
}
