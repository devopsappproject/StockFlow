package ma.isga.stockflow.controller;

import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.*;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/stock")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR','GESTIONNAIRE')")
public class StockController {
    private final StockService service;
    private final ProduitRepository produits;

    public StockController(StockService service, ProduitRepository produits) {
        this.service = service;
        this.produits = produits;
    }

    @GetMapping
    public String formulaire(Model model) {
        model.addAttribute("produits", produits.findAll());
        return "stock/formulaire";
    }

    @PostMapping
    public String enregistrer(
            @RequestParam Long produitId,
            @RequestParam long quantite,
            @RequestParam String type,
            @RequestParam(defaultValue = "") String motif,
            java.security.Principal principal,
            RedirectAttributes redirect) {
        try {
            service.enregistrer(produitId, quantite, type, motif, principal.getName());
            redirect.addFlashAttribute("messageSucces", "Stock mis a jour.");
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
        }
        return "redirect:/stock";
    }
}
