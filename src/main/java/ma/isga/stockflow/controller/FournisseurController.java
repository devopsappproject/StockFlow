package ma.isga.stockflow.controller;

import jakarta.validation.Valid;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.FournisseurService;
import ma.isga.stockflow.service.MetierException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/fournisseurs")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class FournisseurController {
    private final FournisseurRepository fournisseurs;
    private final FournisseurService service;
    private final ProduitRepository produits;
    private final CommandeRepository commandes;

    public FournisseurController(FournisseurRepository fournisseurs,
                                 FournisseurService service,
                                 ProduitRepository produits, CommandeRepository commandes) {
        this.fournisseurs = fournisseurs;
        this.service = service;
        this.produits = produits;
        this.commandes = commandes;
    }

    @GetMapping
    public String liste(@RequestParam(defaultValue = "") String q,
                        @RequestParam(defaultValue = "asc") String ordre, Model model) {
        var direction = "desc".equals(ordre)
                ? Sort.Direction.DESC
                : Sort.Direction.ASC;
        model.addAttribute("fournisseurs", fournisseurs.findByNomContainingIgnoreCase(
                q.trim(), Sort.by(direction, "nom").and(
                        Sort.by("id"))));
        model.addAttribute("q", q);
        model.addAttribute("ordre", ordre);
        return "fournisseurs/liste";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        var fournisseur = fournisseurs.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("fournisseur", fournisseur);
        model.addAttribute("produits", produits.findByFournisseurIdOrderByNomAsc(id));
        model.addAttribute("commandes", commandes.findByFournisseurIdOrderByIdDesc(id));
        return "fournisseurs/detail";
    }

    @GetMapping("/nouveau")
    public String formulaire(Model model) {
        model.addAttribute("fournisseur", new Fournisseur());
        return "fournisseurs/formulaire";
    }

    @PostMapping
    public String creer(@Valid @ModelAttribute Fournisseur fournisseur, BindingResult erreurs,
                        Model model, RedirectAttributes redirect) {
        if (erreurs.hasErrors()) return "fournisseurs/formulaire";
        try {
            service.creer(fournisseur);
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "fournisseurs/formulaire";
        }
        redirect.addFlashAttribute("messageSucces", "Fournisseur créé avec succès.");
        return "redirect:/fournisseurs";
    }
}
