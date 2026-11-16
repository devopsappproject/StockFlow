package ma.isga.stockflow.controller;

import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.service.ProduitService;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Consultation et recherche des produits.
 *
 * Accessible aux administrateurs et aux gestionnaires, comme les fournisseurs.
 * Le controle est double : regle d'URL dans SecurityConfig + @PreAuthorize.
 */
@Controller
@RequestMapping("/produits")
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class ProduitController {

    /** Nombre de liens de pagination affiches de part et d'autre de la page courante. */
    private static final int FENETRE_PAGINATION = 2;

    private final ProduitService service;

    public ProduitController(ProduitService service) {
        this.service = service;
    }

    @GetMapping
    public String liste(@RequestParam(required = false) String recherche,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size,
                        @RequestParam(defaultValue = ProduitService.TRI_DEFAUT) String tri,
                        @RequestParam(defaultValue = "asc") String dir,
                        Model model) {

        Page<Produit> pageProduits = service.rechercher(recherche, page, size, tri, dir);

        model.addAttribute("pageActive", "produits");
        model.addAttribute("recherche", recherche == null ? "" : recherche);
        model.addAttribute("pageProduits", pageProduits);
        model.addAttribute("produits", pageProduits.getContent());
        model.addAttribute("tri", tri);
        model.addAttribute("dir", dir);
        model.addAttribute("taille", size);
        model.addAttribute("numerosPage", numerosDePage(pageProduits));

        return "produits/liste";
    }

    /** Fenetre de numeros de page autour de la page courante (evite d'en afficher des milliers). */
    private List<Integer> numerosDePage(Page<Produit> pageProduits) {
        int total = pageProduits.getTotalPages();
        if (total <= 0) {
            return List.of();
        }
        int courant = pageProduits.getNumber();
        int debut = Math.max(0, courant - FENETRE_PAGINATION);
        int fin = Math.min(total - 1, courant + FENETRE_PAGINATION);
        return IntStream.rangeClosed(debut, fin).boxed().toList();
    }
}
