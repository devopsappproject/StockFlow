package ma.isga.stockflow.controller;

import jakarta.servlet.http.HttpServletResponse;
import ma.isga.stockflow.model.AlerteStock;
import ma.isga.stockflow.service.AlerteStockService;
import ma.isga.stockflow.service.JournalExportService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;

/**
 * Alertes de stock faible : consultation et export CSV (SAD-43 / US-35).
 *
 * <p>La liste est volontairement minimale : elle existe pour pouvoir filtrer
 * et declencher l'export. US-25 la completera (compteur dans la barre de
 * navigation, lien vers la fiche produit, resolution manuelle).</p>
 */
@Controller
@RequestMapping("/alertes")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class AlerteController {

    private final AlerteStockService service;
    private final ExportCsvService exportCsv;
    private final JournalExportService journalExport;

    public AlerteController(AlerteStockService service,
                            ExportCsvService exportCsv,
                            JournalExportService journalExport) {
        this.service = service;
        this.exportCsv = exportCsv;
        this.journalExport = journalExport;
    }

    @GetMapping
    public String liste(@RequestParam(required = false) String statut, Model model) {
        AlerteStockService.Filtre filtre = AlerteStockService.Filtre.depuis(statut);

        model.addAttribute("pageActive", "alertes");
        model.addAttribute("alertes", service.lister(filtre));
        model.addAttribute("filtre", filtre.getCle());
        model.addAttribute("nombreActives", service.nombreActives());
        return "alertes/liste";
    }

    /**
     * Telecharge les alertes correspondant au filtre actif.
     *
     * <p>Sans parametre, l'export ne contient que les alertes actives : c'est
     * le cas d'usage du ticket, preparer un reapprovisionnement.</p>
     */
    @GetMapping("/export.csv")
    public void exporterCsv(@RequestParam(required = false) String statut,
                            HttpServletResponse response,
                            Principal principal) throws IOException {

        AlerteStockService.Filtre filtre = AlerteStockService.Filtre.depuis(statut);
        List<AlerteStock> lignes = service.lister(filtre);

        String nomFichier = exportCsv.nomFichier("alertes-" + filtre.getCle());
        response.setContentType(exportCsv.typeContenu());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                exportCsv.enteteContentDisposition(nomFichier));

        service.ecrireCsv(lignes, response.getOutputStream());
        journalExport.enregistrer(nomUtilisateur(principal), "alertes", lignes.size());
    }

    private String nomUtilisateur(Principal principal) {
        return principal == null ? "inconnu" : principal.getName();
    }
}
