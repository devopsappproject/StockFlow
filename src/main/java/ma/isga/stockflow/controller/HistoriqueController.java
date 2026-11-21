package ma.isga.stockflow.controller;

import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.HistoriqueService;
import ma.isga.stockflow.service.MetierException;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@Controller
@RequestMapping("/stock/historique")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR','GESTIONNAIRE')")
public class HistoriqueController {
    private final HistoriqueService historique;
    private final ProduitRepository produits;

    public HistoriqueController(HistoriqueService historique, ProduitRepository produits) {
        this.historique = historique;
        this.produits = produits;
    }

    @GetMapping
    public String liste(
            @RequestParam(required = false) Long produitId,
            @RequestParam(defaultValue = "") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate debut,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate fin,
            @RequestParam(defaultValue = "") String utilisateur,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        model.addAttribute("produits", produits.findAll());
        model.addAttribute("produitId", produitId);
        model.addAttribute("type", type);
        model.addAttribute("debut", debut);
        model.addAttribute("fin", fin);
        model.addAttribute("utilisateur", utilisateur);
        try {
            model.addAttribute(
                    "resultat",
                    historique.rechercher(produitId, type, debut, fin, utilisateur, page));
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            model.addAttribute("resultat", org.springframework.data.domain.Page.empty());
        }
        return "stock/historique";
    }
}
