package ma.isga.stockflow.controller;

import jakarta.validation.Valid;
import ma.isga.stockflow.dto.UtilisateurForm;
import ma.isga.stockflow.model.Role;
import ma.isga.stockflow.model.Utilisateur;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.JournalExportService;
import ma.isga.stockflow.service.PolitiqueMotDePasse;
import ma.isga.stockflow.service.UtilisateurService;
import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

/**
 * Gestion des comptes utilisateurs (US-01), reservee aux administrateurs (US-05).
 *
 * La restriction est doublee : regle d'URL dans SecurityConfig + @PreAuthorize
 * au niveau de la classe. Les deux controles sont cote serveur.
 */
@Controller
@RequestMapping("/utilisateurs")
@PreAuthorize("hasRole('ADMINISTRATEUR')")
public class UtilisateurController {

    /**
     * Colonnes de l'export CSV des comptes (SAD-44 / US-36).
     *
     * Volontairement limitees aux cinq colonnes du ticket. Aucune donnee
     * d'authentification n'y figure : ni le hash du mot de passe, ni le
     * compteur de tentatives, ni la date de verrouillage. Ajouter une colonne
     * ici doit rester une decision consciente.
     */
    private static final List<ColonneCsv<Utilisateur>> COLONNES_EXPORT = List.of(
            ColonneCsv.de("Nom", Utilisateur::getNom),
            ColonneCsv.de("Email", Utilisateur::getEmail),
            ColonneCsv.de("Role", u -> u.getRole().getLibelle()),
            ColonneCsv.de("Statut", u -> u.isActif() ? "Actif" : "Desactive"),
            ColonneCsv.de("Date de creation", u -> FormatCsv.date(u.getDateCreation())));

    private final UtilisateurService service;
    private final ExportCsvService export;
    private final JournalExportService journalExport;

    public UtilisateurController(UtilisateurService service, ExportCsvService export,
                                 JournalExportService journalExport) {
        this.service = service;
        this.export = export;
        this.journalExport = journalExport;
    }

    @ModelAttribute("roles")
    public Role[] roles() {
        return Role.values();
    }

    @ModelAttribute("politique")
    public String politique() {
        return PolitiqueMotDePasse.DESCRIPTION;
    }

    // ---------- Liste et recherche ----------

    @GetMapping
    public String liste(@RequestParam(required = false) String recherche, Model model) {
        model.addAttribute("pageActive", "utilisateurs");
        model.addAttribute("utilisateurs", service.rechercher(recherche));
        model.addAttribute("recherche", recherche == null ? "" : recherche);
        return "utilisateurs/liste";
    }

    // ---------- Export CSV (SAD-44 / US-36) ----------

    /**
     * Exporte les comptes en CSV.
     *
     * L'acces est reserve aux administrateurs par la regle d'URL de
     * SecurityConfig et par le @PreAuthorize porte par cette classe : un
     * gestionnaire recoit une erreur 403, comme pour le reste du module.
     *
     * La recherche active est appliquee a l'export, afin que le fichier
     * corresponde a ce que l'administrateur a sous les yeux.
     */
    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> exporter(
            @RequestParam(required = false) String recherche,
            Authentication auth) {

        List<Utilisateur> comptes = service.rechercher(recherche);
        String nomFichier = export.nomFichier("utilisateurs");
        String utilisateur = nomUtilisateur(auth);

        StreamingResponseBody corps = sortie -> {
            export.ecrire(comptes, COLONNES_EXPORT, sortie);
            journalExport.enregistrer(utilisateur, "utilisateurs", comptes.size());
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, export.typeContenu())
                .header(HttpHeaders.CONTENT_DISPOSITION, export.enteteContentDisposition(nomFichier))
                .body(corps);
    }

    private String nomUtilisateur(Authentication auth) {
        return auth == null ? "inconnu" : auth.getName();
    }

    // ---------- Creation ----------

    @GetMapping("/nouveau")
    public String formulaireCreation(Model model) {
        model.addAttribute("pageActive", "utilisateurs");
        model.addAttribute("form", new UtilisateurForm());
        return "utilisateurs/formulaire";
    }

    @PostMapping("/nouveau")
    public String creer(@Valid @ModelAttribute("form") UtilisateurForm form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes redirect) {

        model.addAttribute("pageActive", "utilisateurs");

        if (binding.hasErrors()) {
            return "utilisateurs/formulaire";
        }
        try {
            Utilisateur cree = service.creer(form);
            redirect.addFlashAttribute("messageSucces",
                    "Compte cree pour " + cree.getNom()
                            + ". Le mot de passe provisoire devra etre change a la premiere connexion.");
            return "redirect:/utilisateurs";
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "utilisateurs/formulaire";
        }
    }

    // ---------- Modification ----------

    @GetMapping("/{id}/modifier")
    public String formulaireModification(@PathVariable Long id, Model model) {
        model.addAttribute("pageActive", "utilisateurs");
        model.addAttribute("form", UtilisateurForm.depuis(service.parId(id)));
        return "utilisateurs/formulaire";
    }

    @PostMapping("/{id}/modifier")
    public String modifier(@PathVariable Long id,
                           @Valid @ModelAttribute("form") UtilisateurForm form,
                           BindingResult binding,
                           Model model,
                           RedirectAttributes redirect) {

        model.addAttribute("pageActive", "utilisateurs");
        form.setId(id);

        if (binding.hasErrors()) {
            return "utilisateurs/formulaire";
        }
        try {
            Utilisateur modifie = service.modifier(id, form);
            redirect.addFlashAttribute("messageSucces",
                    "Compte de " + modifie.getNom() + " mis a jour.");
            return "redirect:/utilisateurs";
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "utilisateurs/formulaire";
        }
    }

    // ---------- Activation / desactivation ----------

    @PostMapping("/{id}/activation")
    public String basculerActivation(@PathVariable Long id,
                                     Authentication auth,
                                     RedirectAttributes redirect) {
        Utilisateur cible = service.parId(id);

        // Garde-fou : on ne se desactive pas soi-meme.
        if (cible.getEmail().equalsIgnoreCase(auth.getName())) {
            redirect.addFlashAttribute("messageErreur",
                    "Vous ne pouvez pas desactiver votre propre compte.");
            return "redirect:/utilisateurs";
        }

        Utilisateur maj = service.basculerActivation(id);
        redirect.addFlashAttribute("messageSucces",
                "Compte de " + maj.getNom() + (maj.isActif() ? " active." : " desactive."));
        return "redirect:/utilisateurs";
    }

    // ---------- Reinitialisation du mot de passe (US-04) ----------

    @PostMapping("/{id}/reinitialiser")
    public String reinitialiser(@PathVariable Long id,
                                @RequestParam String motDePasseProvisoire,
                                RedirectAttributes redirect) {
        try {
            Utilisateur maj = service.reinitialiserMotDePasse(id, motDePasseProvisoire);
            redirect.addFlashAttribute("messageSucces",
                    "Mot de passe provisoire defini pour " + maj.getNom()
                            + ". Le changement sera demande a sa prochaine connexion.");
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
        }
        return "redirect:/utilisateurs";
    }

    // ---------- Deverrouillage (US-02) ----------

    @PostMapping("/{id}/deverrouiller")
    public String deverrouiller(@PathVariable Long id, RedirectAttributes redirect) {
        Utilisateur maj = service.deverrouiller(id);
        redirect.addFlashAttribute("messageSucces", "Compte de " + maj.getNom() + " deverrouille.");
        return "redirect:/utilisateurs";
    }
}
