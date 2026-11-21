package ma.isga.stockflow.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import ma.isga.stockflow.dto.ProduitForm;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.service.JournalExportService;
import ma.isga.stockflow.service.MetierException;
import ma.isga.stockflow.service.ProduitService;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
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
    private final ExportCsvService exportCsv;
    private final JournalExportService journalExport;

    public ProduitController(ProduitService service, ExportCsvService exportCsv,
                             JournalExportService journalExport) {
        this.service = service;
        this.exportCsv = exportCsv;
        this.journalExport = journalExport;
    }

    @GetMapping
    public String liste(@RequestParam(required = false) String recherche,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "20") int size,
                        @RequestParam(defaultValue = ProduitService.TRI_DEFAUT) String tri,
                        @RequestParam(defaultValue = "asc") String dir,
                        @RequestParam(defaultValue = "false") boolean archives,
                        Model model) {

        Page<Produit> pageProduits = service.rechercher(recherche, page, size, tri, dir, archives);

        model.addAttribute("pageActive", "produits");
        model.addAttribute("recherche", recherche == null ? "" : recherche);
        model.addAttribute("archives", archives);
        model.addAttribute("pageProduits", pageProduits);
        model.addAttribute("produits", pageProduits.getContent());
        model.addAttribute("tri", tri);
        model.addAttribute("dir", dir);
        // "sens" est l'alias utilise par le lien d'export, "dir" par la liste.
        model.addAttribute("sens", dir);
        model.addAttribute("taille", size);
        model.addAttribute("numerosPage", numerosDePage(pageProduits));

        return "produits/liste";
    }

    // ---------- Export CSV (SAD-38) ----------

    /**
     * Telecharge les produits correspondant aux filtres actifs de la liste.
     * Route litterale declaree avant les routes a variable pour ne pas etre
     * interpretee comme une route d'element.
     *
     * <p>Les parametres sont les memes que ceux de {@link #liste} (recherche,
     * archives, tri, sens), sauf la pagination : l'export contient tout ce que
     * l'utilisateur voit, sur toutes les pages.</p>
     */
    @GetMapping("/export.csv")
    public void exporterCsv(@RequestParam(required = false) String recherche,
                            @RequestParam(defaultValue = "false") boolean archives,
                            @RequestParam(defaultValue = ProduitService.TRI_DEFAUT) String tri,
                            @RequestParam(required = false) String dir,
                            @RequestParam(required = false) String sens,
                            HttpServletResponse response,
                            Principal principal) throws IOException {

        String direction = sens == null || sens.isBlank() ? dir : sens;
        List<Produit> produits = service.listerPourExport(recherche, archives, tri, direction);

        // Nom construit cote serveur : jamais de donnee saisie par l'utilisateur.
        String nomFichier = "produits-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".csv";
        response.setContentType(exportCsv.typeContenu());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, exportCsv.enteteContentDisposition(nomFichier));

        // La liste est deja chargee (fournisseurs inclus) dans la transaction du
        // service : l'ecriture se fait ensuite ligne par ligne dans la reponse.
        service.ecrireCsv(produits, response.getOutputStream());
        journalExport.enregistrer(nomUtilisateur(principal), "produits", produits.size());
    }

    // ---------- Creation (US-06) ----------

    @GetMapping("/nouveau")
    public String formulaireCreation(Model model) {
        model.addAttribute("pageActive", "produits");
        model.addAttribute("form", new ProduitForm());
        model.addAttribute("fournisseurs", service.fournisseursActifs());
        return "produits/formulaire";
    }

    @PostMapping("/nouveau")
    public String creer(@Valid @ModelAttribute("form") ProduitForm form,
                        BindingResult binding,
                        Model model,
                        RedirectAttributes redirect) {

        model.addAttribute("pageActive", "produits");
        // Le select doit rester alimente, y compris quand la validation echoue.
        model.addAttribute("fournisseurs", service.fournisseursActifs());

        if (binding.hasErrors()) {
            return "produits/formulaire";
        }
        try {
            Produit cree = service.creer(form);
            redirect.addFlashAttribute("messageSucces",
                    "Produit " + cree.getReference() + " cree avec succes.");
            return "redirect:/produits";
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "produits/formulaire";
        }
    }

    // ---------- Fiche detaillee (US-10 / SAD-10) ----------

    /**
     * Fiche d'un produit : informations, stock, fournisseur, alertes et
     * 10 derniers mouvements.
     */
    @GetMapping("/{id}")
    public String fiche(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        try {
            Produit produit = service.parId(id);

            model.addAttribute("pageActive", "produits");
            model.addAttribute("produit", produit);
            model.addAttribute("mouvements", service.derniersMouvements(id));
            model.addAttribute("alertes", service.alertesNonResolues(id));
            return "produits/fiche";
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            return "redirect:/produits";
        }
    }

    // ---------- Modification (US-07) ----------

    @GetMapping("/{id}/modifier")
    public String formulaireModification(@PathVariable Long id,
                                         Model model,
                                         RedirectAttributes redirect) {
        try {
            model.addAttribute("pageActive", "produits");
            Produit produit = service.parId(id);
            // Un produit archive n'est plus modifiable, meme si on ouvre
            // directement l'URL du formulaire : le bouton masque n'est qu'un confort.
            if (produit.isArchive()) {
                throw new MetierException(ProduitService.MESSAGE_ARCHIVE);
            }
            model.addAttribute("form", ProduitForm.depuis(produit));
            model.addAttribute("fournisseurs", service.fournisseursActifs());
            return "produits/formulaire";
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
            return "redirect:/produits";
        }
    }

    @PostMapping("/{id}/modifier")
    public String modifier(@PathVariable Long id,
                           @Valid @ModelAttribute("form") ProduitForm form,
                           BindingResult binding,
                           Model model,
                           RedirectAttributes redirect) {

        model.addAttribute("pageActive", "produits");
        // Le select doit rester alimente, y compris quand la validation echoue.
        model.addAttribute("fournisseurs", service.fournisseursActifs());
        form.setId(id);

        try {
            // La reference et le stock sont recharges de la base : le formulaire
            // reaffiche toujours les vraies valeurs, meme apres une tentative de
            // falsification ou une erreur de validation.
            Produit existant = service.parId(id);
            form.setReference(existant.getReference());
            form.setStockActuel(existant.getStockActuel());

            if (binding.hasErrors()) {
                return "produits/formulaire";
            }
            Produit modifie = service.modifier(id, form);
            redirect.addFlashAttribute("messageSucces",
                    "Produit " + modifie.getReference() + " mis a jour.");
            return "redirect:/produits";
        } catch (MetierException e) {
            model.addAttribute("messageErreur", e.getMessage());
            return "produits/formulaire";
        }
    }

    // ---------- Archivage / reactivation (US-08) ----------

    /** Suppression logique : le produit disparait des listes, pas de la base. */
    @PostMapping("/{id}/archiver")
    public String archiver(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            Produit archive = service.archiver(id);
            redirect.addFlashAttribute("messageSucces",
                    "Produit " + archive.getReference() + " archive. Son historique reste consultable.");
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
        }
        return "redirect:/produits";
    }

    /** Remet le produit dans les listes par defaut et dans les nouvelles commandes. */
    @PostMapping("/{id}/reactiver")
    public String reactiver(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            Produit reactifie = service.reactiver(id);
            redirect.addFlashAttribute("messageSucces",
                    "Produit " + reactifie.getReference() + " reactive.");
        } catch (MetierException e) {
            redirect.addFlashAttribute("messageErreur", e.getMessage());
        }
        return "redirect:/produits";
    }

    private String nomUtilisateur(Principal principal) {
        return principal == null ? "inconnu" : principal.getName();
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
