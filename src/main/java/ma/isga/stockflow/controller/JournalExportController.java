package ma.isga.stockflow.controller;

import ma.isga.stockflow.service.JournalExportService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/administration/exports")
@PreAuthorize("hasRole('ADMINISTRATEUR')")
public class JournalExportController {

    private final JournalExportService service;

    public JournalExportController(JournalExportService service) {
        this.service = service;
    }

    @GetMapping
    public String liste(@RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute("pageActive", "exports");
        model.addAttribute("resultat", service.lister(page));
        model.addAttribute("moisConservation", JournalExportService.MOIS_CONSERVATION);
        return "administration/exports";
    }
}
