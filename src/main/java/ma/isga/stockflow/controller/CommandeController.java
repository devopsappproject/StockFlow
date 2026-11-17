package ma.isga.stockflow.controller;

import jakarta.validation.Valid;
import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.dto.ProduitOption;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.service.CommandeService;
import ma.isga.stockflow.service.MetierException;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.List;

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

    @GetMapping("/nouveau")
    public String formulaireCreation(Model model) {
        CommandeForm form = new CommandeForm();
        form.getLignes().add(new LigneCommandeForm());
        return formulaire(model, form);
    }

    @PostMapping("/nouveau")
    public String creer(@Valid @ModelAttribute("form") CommandeForm form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes redirect) {

        if (binding.hasErrors()) {
            return formulaire(model, form);
        }

        try {
            Commande cree = service.creer(form);
            redirect.addFlashAttribute("messageSucces",
                    "Commande " + cree.getNumero() + " creee avec succes.");
            return "redirect:/commandes/" + cree.getId();
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return formulaire(model, form);
        }
    }

    @GetMapping("/produits")
    @ResponseBody
    public List<ProduitOption> produits(@RequestParam Long fournisseurId) {
        return service.produitsProposables(fournisseurId);
    }

    private String formulaire(Model model, CommandeForm form) {
        model.addAttribute("pageActive", "commandes");
        model.addAttribute("form", form);
        model.addAttribute("fournisseurs", service.fournisseursActifs());
        model.addAttribute("produits", service.produitsProposables(form.getFournisseurId()));
        return "commandes/formulaire";
    }
}
