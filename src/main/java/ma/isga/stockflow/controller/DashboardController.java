package ma.isga.stockflow.controller;

import jakarta.servlet.http.HttpServletResponse;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.service.JournalExportService;
import ma.isga.stockflow.service.TableauDeBord;
import ma.isga.stockflow.service.TableauDeBordService;
import ma.isga.stockflow.service.UtilisateurService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;

/**
 * Page d'accueil : le tableau de bord (SAD-28) et l'export de ses
 * indicateurs (SAD-45).
 *
 * <p>Le controleur ne calcule rien. Il demande au {@link TableauDeBordService}
 * un objet complet et le pose dans le modele ; la vue se contente de
 * l'afficher.</p>
 */
@Controller
public class DashboardController {

    /** Route de l'export, volontairement a cote de celle du tableau de bord. */
    public static final String CHEMIN_EXPORT = "/tableau-de-bord/export.csv";

    private final TableauDeBordService tableauDeBord;
    private final UtilisateurService utilisateurs;
    private final ExportCsvService exportCsv;
    private final JournalExportService journalExport;

    public DashboardController(TableauDeBordService tableauDeBord,
                               UtilisateurService utilisateurs,
                               ExportCsvService exportCsv,
                               JournalExportService journalExport) {
        this.tableauDeBord = tableauDeBord;
        this.utilisateurs = utilisateurs;
        this.exportCsv = exportCsv;
        this.journalExport = journalExport;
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

    /**
     * Telecharge les indicateurs du tableau de bord au format CSV (US-37).
     *
     * <p>Aucune regle d'acces n'est ajoutee : l'export suit exactement la
     * visibilite du tableau de bord lui-meme, ouvert a tout utilisateur
     * authentifie par la configuration de securite.</p>
     */
    @GetMapping(CHEMIN_EXPORT)
    public void exporterIndicateurs(HttpServletResponse response,
                                    Principal principal) throws IOException {

        List<TableauDeBord.Indicateur> lignes = tableauDeBord.indicateurs();

        String nomFichier = exportCsv.nomFichier("indicateurs");
        response.setContentType(exportCsv.typeContenu());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                exportCsv.enteteContentDisposition(nomFichier));

        tableauDeBord.ecrireCsv(lignes, response.getOutputStream());
        journalExport.enregistrer(nomUtilisateur(principal), "indicateurs", lignes.size());
    }

    private String nomUtilisateur(Principal principal) {
        return principal == null ? "inconnu" : principal.getName();
    }
}
