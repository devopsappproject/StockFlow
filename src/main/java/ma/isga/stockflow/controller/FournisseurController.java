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
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class FournisseurController {
    private final FournisseurRepository fournisseurs;

    public FournisseurController(FournisseurRepository fournisseurs) {
        this.fournisseurs = fournisseurs;
    }

    @GetMapping("/nouveau")
    public String formulaire(Model model) {
        model.addAttribute("fournisseur", new Fournisseur());
        return "fournisseurs/formulaire";
    }

    @PostMapping
    public String creer(@Valid @ModelAttribute Fournisseur fournisseur, BindingResult erreurs,
                        RedirectAttributes redirect) {
        if (erreurs.hasErrors()) return "fournisseurs/formulaire";
        fournisseurs.save(fournisseur);
        redirect.addFlashAttribute("messageSucces", "Fournisseur créé avec succès.");
        return "redirect:/fournisseurs/nouveau";
    }
}
