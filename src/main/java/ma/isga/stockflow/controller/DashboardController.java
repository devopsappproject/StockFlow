package ma.isga.stockflow.controller;

import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.service.TableauDeBordService;
import ma.isga.stockflow.service.UtilisateurService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Page d'accueil : le tableau de bord (SAD-28).
 *
 * <p>Le controleur ne calcule rien. Il demande au {@link TableauDeBordService}
 * un objet complet et le pose dans le modele ; la vue se contente de
 * l'afficher.</p>
 */
@Controller
public class DashboardController {

    private final TableauDeBordService tableauDeBord;
    private final UtilisateurService utilisateurs;

    public DashboardController(TableauDeBordService tableauDeBord, UtilisateurService utilisateurs) {
        this.tableauDeBord = tableauDeBord;
        this.utilisateurs = utilisateurs;
    }

    @GetMapping("/")
    public String accueil(Model model) {
        model.addAttribute("pageActive", "dashboard");
        model.addAttribute("tdb", tableauDeBord.construire());

        // Indicateurs de comptes, visibles des seuls administrateurs.
        model.addAttribute("nombreUtilisateurs", utilisateurs.nombreTotal());
        model.addAttribute("nombreActifs", utilisateurs.nombreActifs());
        model.addAttribute("nombreAdministrateurs", utilisateurs.nombreParRole(Role.ADMINISTRATEUR));
        return "dashboard";
    }
}
