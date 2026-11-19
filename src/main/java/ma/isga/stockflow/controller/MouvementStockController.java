package ma.isga.stockflow.controller;

import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.MouvementStockService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.security.Principal;

@Controller
@RequestMapping("/stock")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class MouvementStockController {
    private final ProduitRepository produits;
    private final MouvementStockService service;

    public MouvementStockController(ProduitRepository produits, MouvementStockService service) {
        this.produits = produits;
        this.service = service;
    }

    @GetMapping("/entree")
    public String formulaire(Model model) {
        model.addAttribute("produits", produits.findAll().stream().filter(p -> !p.isArchive()).toList());
        model.addAttribute("sortie", false);
        return "stock/mouvement";
    }

    @GetMapping("/sortie")
    public String sortie(Model model) {
        formulaire(model);
        model.addAttribute("sortie", true);
        return "stock/mouvement";
    }

    @PostMapping("/{operation:entree|sortie}")
    public String enregistrer(@PathVariable String operation, @RequestParam Long produitId, @RequestParam int quantite,
                              @RequestParam(defaultValue = "") String motif,
                              Principal principal, RedirectAttributes redirect) {
        try {
            if ("sortie".equals(operation)) service.sortir(produitId, quantite, motif, principal.getName());
            else service.enregistrer(produitId, quantite, motif, principal.getName());
            redirect.addFlashAttribute("messageSucces", "Mouvement enregistré. Le stock a été mis à jour.");
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            redirect.addFlashAttribute("produitId", produitId);
            redirect.addFlashAttribute("quantite", quantite);
            redirect.addFlashAttribute("motif", motif);
        }
        return "redirect:/stock/" + operation;
    }
}
