package ma.isga.stockflow.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.service.CommandeService;
import ma.isga.stockflow.service.JournalExportService;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;

@Controller
@RequestMapping("/commandes")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR','GESTIONNAIRE')")
public class CommandeController {

    private final CommandeService service;
    private final FournisseurRepository fournisseurs;
    private final ExportCsvService exportCsv;
    private final JournalExportService journalExport;

    public CommandeController(CommandeService service, FournisseurRepository fournisseurs,
                             ExportCsvService exportCsv, JournalExportService journalExport) {
        this.service = service;
        this.fournisseurs = fournisseurs;
        this.exportCsv = exportCsv;
        this.journalExport = journalExport;
    }

    @GetMapping
    public String liste(@RequestParam(required = false) StatutCommande statut,
                        @RequestParam(required = false) Long fournisseurId,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                        Model model) {
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("commandes", service.filtrer(statut, fournisseurId, debut, fin));
        model.addAttribute("statuts", StatutCommande.values());
        model.addAttribute("fournisseurs", fournisseurs.findAll(Sort.by("nom")));
        model.addAttribute("statutSelectionne", statut);
        model.addAttribute("fournisseurSelectionne", fournisseurId);
        model.addAttribute("debut", debut);
        model.addAttribute("fin", fin);
        return "commandes/liste";
    }

    @GetMapping("/export.csv")
    public void exporterCsv(@RequestParam(required = false) StatutCommande statut,
                            @RequestParam(required = false) Long fournisseurId,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate debut,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fin,
                            HttpServletResponse response,
                            Principal principal) throws IOException {
        List<Commande> commandes = service.listerPourExport(statut, fournisseurId, debut, fin);
        String nomFichier = exportCsv.nomFichier("commandes");
        response.setContentType(exportCsv.typeContenu());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, exportCsv.enteteContentDisposition(nomFichier));
        service.ecrireCsv(commandes, response.getOutputStream());
        journalExport.enregistrer(nomUtilisateur(principal), "commandes", commandes.size());
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("commande", service.detail(id));
        return "commandes/detail";
    }

    @GetMapping("/{id}/export.csv")
    public void exporterDetailCsv(@PathVariable Long id, HttpServletResponse response,
                                  Principal principal) throws IOException {
        Commande commande = service.detail(id);
        String nomFichier = exportCsv.nomFichier("commande-" + commande.getNumero());
        response.setContentType(exportCsv.typeContenu());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, exportCsv.enteteContentDisposition(nomFichier));
        service.ecrireDetailCsv(commande, response.getOutputStream());
        journalExport.enregistrer(nomUtilisateur(principal),
                "commande-" + commande.getNumero(), commande.getLignes().size());
    }

    @GetMapping("/nouveau")
    public String formulaireCreation(@RequestParam(required = false) Long fournisseurId, Model model) {
        CommandeForm form = new CommandeForm();
        form.setFournisseurId(fournisseurId);
        form.getLignes().add(new LigneCommandeForm());
        return formulaire(model, form);
    }

    @PostMapping("/nouveau")
    public String creer(@Valid @ModelAttribute("form") CommandeForm form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes redirect,
                        Principal principal) {

        if (binding.hasErrors()) {
            return formulaire(model, form);
        }

        try {
            String creePar = principal == null ? null : principal.getName();
            Commande cree = service.creer(form, creePar);
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + cree.getNumero() + " creee avec succes.");
            return "redirect:/commandes/" + cree.getId();
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return formulaire(model, form);
        }
    }

    // ---------- Modification d'une commande en attente (US-19) ----------

    @GetMapping("/{id}/modifier")
    public String formulaireModification(@PathVariable Long id,
                                         Model model,
                                         RedirectAttributes redirect) {
        Commande commande;
        try {
            commande = service.detail(id);
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            return "redirect:/commandes";
        }
        if (!commande.estModifiable()) {
            return commanderNonModifiable(commande, redirect);
        }
        return preparerModification(model, commande, CommandeForm.depuis(commande));
    }

    @PostMapping("/{id}/modifier")
    public String modifier(@PathVariable Long id,
                           @Valid @ModelAttribute("form") CommandeForm form,
                           BindingResult binding,
                           Model model,
                           RedirectAttributes redirect) {

        Commande commande;
        try {
            commande = service.detail(id);
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            return "redirect:/commandes";
        }
        if (!commande.estModifiable()) {
            return commanderNonModifiable(commande, redirect);
        }
        if (binding.hasErrors()) {
            return preparerModification(model, commande, form);
        }

        try {
            Commande modifiee = service.modifier(id, form);
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + modifiee.getNumero() + " modifiee avec succes.");
            return "redirect:/commandes/" + modifiee.getId();
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return preparerModification(model, commande, form);
        }
    }

    @PostMapping("/{id}/valider")
    public String valider(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            Commande validee = service.valider(id);
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + validee.getNumero() + " validee avec succes.");
            return "redirect:/commandes/" + validee.getId();
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            if ("Commande introuvable.".equals(e.getMessage())) {
                return "redirect:/commandes";
            }
            return "redirect:/commandes/" + id;
        }
    }

    @PostMapping("/{id}/receptionner")
    public String receptionner(@PathVariable Long id, Principal principal, RedirectAttributes redirect) {
        try {
            Commande livree = service.receptionner(id, principal.getName());
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + livree.getNumero() + " receptionnee avec succes.");
            return "redirect:/commandes/" + livree.getId();
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            if ("Commande introuvable.".equals(e.getMessage())) {
                return "redirect:/commandes";
            }
            return "redirect:/commandes/" + id;
        }
    }

    @PostMapping("/{id}/annuler")
    public String annuler(@PathVariable Long id,
                          @RequestParam String motif,
                          RedirectAttributes redirect) {
        try {
            Commande annulee = service.annuler(id, motif);
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + annulee.getNumero() + " annulee avec succes.");
            return "redirect:/commandes/" + annulee.getId();
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            if ("Commande introuvable.".equals(e.getMessage())) {
                return "redirect:/commandes";
            }
            return "redirect:/commandes/" + id;
        }
    }

    private String nomUtilisateur(Principal principal) {
        return principal == null ? "inconnu" : principal.getName();
    }

    private String commanderNonModifiable(Commande commande, RedirectAttributes redirect) {
        redirect.addFlashAttribute("messageErreur", CommandeService.MESSAGE_NON_MODIFIABLE);
        return "redirect:/commandes/" + commande.getId();
    }

    private String preparerModification(Model model, Commande commande, CommandeForm form) {
        form.setFournisseurId(commande.getFournisseur().getId());
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("commande", commande);
        model.addAttribute("form", form);
        model.addAttribute("produits", service.produitsModifiables(commande));
        return "commandes/modifier";
    }

    private String formulaire(Model model, CommandeForm form) {
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("form", form);
        model.addAttribute("fournisseurs", service.fournisseursActifs());
        model.addAttribute("produits", service.produitsProposables(form.getFournisseurId()));
        return "commandes/formulaire";
    }
}
