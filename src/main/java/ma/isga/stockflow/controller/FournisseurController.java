package ma.isga.stockflow.controller;

import jakarta.validation.Valid;

import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.FournisseurRepository;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/fournisseurs")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR','GESTIONNAIRE')")
public class FournisseurController {
    private final FournisseurRepository repository;
    private final ma.isga.stockflow.service.FournisseurService service;
    private final ma.isga.stockflow.repository.ProduitRepository produits;
    private final ma.isga.stockflow.repository.CommandeRepository commandes;

    public FournisseurController(
            FournisseurRepository repository,
            ma.isga.stockflow.service.FournisseurService service,
            ma.isga.stockflow.repository.ProduitRepository produits,
            ma.isga.stockflow.repository.CommandeRepository commandes) {
        this.repository = repository;
        this.service = service;
        this.produits = produits;
        this.commandes = commandes;
    }

    @GetMapping
    public String liste(
            @RequestParam(defaultValue = "") String recherche,
            @RequestParam(defaultValue = "asc") String ordre,
            Model model) {
        var direction =
                "desc".equals(ordre)
                        ? org.springframework.data.domain.Sort.Direction.DESC
                        : org.springframework.data.domain.Sort.Direction.ASC;
        model.addAttribute(
                "fournisseurs",
                repository
                        .findAll(org.springframework.data.domain.Sort.by(direction, "nom"))
                        .stream()
                        .filter(
                                f ->
                                        f.getNom()
                                                .toLowerCase(java.util.Locale.ROOT)
                                                .contains(
                                                        recherche.toLowerCase(
                                                                java.util.Locale.ROOT)))
                        .toList());
        model.addAttribute("recherche", recherche);
        model.addAttribute("ordre", ordre);
        return "fournisseurs/liste";
    }

    @GetMapping("/{id}")
    public String fiche(@PathVariable Long id, Model model) {
        model.addAttribute("fournisseur", service.obtenir(id));
        model.addAttribute("produits", produits.findByFournisseurId(id));
        model.addAttribute("commandes", commandes.findByFournisseurId(id));
        return "fournisseurs/fiche";
    }

    @GetMapping("/{id}/modifier")
    public String modifier(@PathVariable Long id, Model model) {
        model.addAttribute("fournisseur", service.obtenir(id));
        model.addAttribute("editionId", id);
        return "fournisseurs/formulaire";
    }

    @PostMapping("/{id}/modifier")
    public String modifier(
            @PathVariable Long id,
            @Valid @ModelAttribute Fournisseur fournisseur,
            BindingResult errors,
            Model model,
            RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            model.addAttribute("editionId", id);
            return "fournisseurs/formulaire";
        }
        service.modifier(id, fournisseur);
        redirect.addFlashAttribute("messageSucces", "Fournisseur modifie.");
        return "redirect:/fournisseurs/" + id;
    }

    @PostMapping("/{id}/archiver")
    public String archiver(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            service.archiver(id);
            redirect.addFlashAttribute("messageSucces", "Fournisseur archive.");
        } catch (ma.isga.stockflow.service.MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
        }
        return "redirect:/fournisseurs/" + id;
    }

    @GetMapping("/nouveau")
    public String nouveau(Model model) {
        model.addAttribute("fournisseur", new Fournisseur());
        return "fournisseurs/formulaire";
    }

    @PostMapping
    public String creer(
            @Valid @ModelAttribute Fournisseur fournisseur,
            BindingResult errors,
            RedirectAttributes redirect) {
        if (errors.hasErrors()) return "fournisseurs/formulaire";
        fournisseur.setArchive(false);
        repository.save(fournisseur);
        redirect.addFlashAttribute("messageSucces", "Fournisseur cree avec succes.");
        return "redirect:/fournisseurs/nouveau";
    }
}
