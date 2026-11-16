package ma.isga.stockflow.controller;

import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.service.CommandeService;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Controller
@RequestMapping("/commandes")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR','GESTIONNAIRE')")
public class CommandeController {

    private final CommandeService service;
    private final FournisseurRepository fournisseurs;

    public CommandeController(CommandeService service, FournisseurRepository fournisseurs) {
        this.service = service;
        this.fournisseurs = fournisseurs;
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

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("commande", service.detail(id));
        return "commandes/detail";
    }
}