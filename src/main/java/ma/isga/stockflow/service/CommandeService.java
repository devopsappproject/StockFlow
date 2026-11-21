package ma.isga.stockflow.service;

import ma.isga.stockflow.dto.CommandeForm;
import ma.isga.stockflow.dto.LigneCommandeForm;
import ma.isga.stockflow.dto.ProduitOption;
import ma.isga.stockflow.model.Commande;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.model.LigneCommande;
import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.model.Produit;
import ma.isga.stockflow.model.StatutCommande;
import ma.isga.stockflow.repository.CommandeRepository;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.repository.MouvementStockRepository;
import ma.isga.stockflow.repository.ProduitRepository;
import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import ma.isga.stockflow.service.export.FormatCsv;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class CommandeService {

    public static final String MESSAGE_NON_MODIFIABLE =
            "Seules les commandes en attente peuvent etre modifiees.";
    private static final String PRODUIT_NON_PROPOSABLE =
            "Le produit selectionne n'est pas proposable pour ce fournisseur.";

    public static final List<ColonneCsv<Commande>> COLONNES_EXPORT = List.of(
            ColonneCsv.de("Numéro", c -> FormatCsv.texte(c.getNumero())),
            ColonneCsv.de("Date", c -> FormatCsv.jour(c.getDateCommande())),
            ColonneCsv.de("Fournisseur",
                    c -> c.getFournisseur() == null ? "" : FormatCsv.texte(c.getFournisseur().getNom())),
            ColonneCsv.de("Statut",
                    c -> c.getStatut() == null ? "" : FormatCsv.texte(c.getStatut().getLibelle())),
            ColonneCsv.de("Nombre de lignes", c -> FormatCsv.entier(c.getLignes().size())),
            ColonneCsv.de("Montant total", c -> FormatCsv.montant(c.getMontant())),
            ColonneCsv.de("Créée par", c -> FormatCsv.texte(c.getCreePar())));

    public static final List<ColonneCsv<LigneCommande>> COLONNES_DETAIL_EXPORT = List.of(
            ColonneCsv.de("Référence produit",
                    l -> l.getProduit() == null ? "" : FormatCsv.texte(l.getProduit().getReference())),
            ColonneCsv.de("Nom", l -> FormatCsv.texte(l.getDesignation())),
            ColonneCsv.de("Quantité commandée", l -> FormatCsv.entier(l.getQuantite())),
            ColonneCsv.de("Prix unitaire", l -> FormatCsv.montant(l.getPrixUnitaire())),
            ColonneCsv.de("Sous-total", l -> FormatCsv.montant(l.getTotalLigne())));
    private final CommandeRepository commandes;
    private final FournisseurRepository fournisseurs;
    private final ProduitRepository produits;
    private final MouvementStockRepository mouvements;
    private final ExportCsvService exportCsv;
    private final AlerteStockService alertes;

    public CommandeService(CommandeRepository commandes,
                           FournisseurRepository fournisseurs,
                           ProduitRepository produits,
                           MouvementStockRepository mouvements,
                           ExportCsvService exportCsv,
                           AlerteStockService alertes) {
        this.commandes = commandes;
        this.fournisseurs = fournisseurs;
        this.produits = produits;
        this.mouvements = mouvements;
        this.exportCsv = exportCsv;
        this.alertes = alertes;
    }

    public List<Commande> filtrer(StatutCommande statut, Long fournisseurId,
                                  LocalDate debut, LocalDate fin) {
        Sort tri = Sort.by(Sort.Direction.DESC, "dateCommande").and(Sort.by(Sort.Direction.DESC, "id"));
        return commandes.filtrer(statut, fournisseurId, debut, fin, tri);
    }

    public List<Commande> listerPourExport(StatutCommande statut, Long fournisseurId,
                                           LocalDate debut, LocalDate fin) {
        Sort tri = Sort.by(Sort.Direction.DESC, "dateCommande").and(Sort.by(Sort.Direction.DESC, "id"));
        return commandes.filtrerPourExport(statut, fournisseurId, debut, fin, tri);
    }

    public void ecrireCsv(Collection<Commande> commandesAExporter, OutputStream sortie) {
        exportCsv.ecrire(commandesAExporter, COLONNES_EXPORT, sortie);
    }

    public void ecrireDetailCsv(Commande commande, OutputStream sortie) {
        Writer writer = new BufferedWriter(new OutputStreamWriter(sortie, StandardCharsets.UTF_8), 8192);
        try {
            writer.write(ExportCsvService.BOM);
            ecrireMeta(writer, "Numéro", FormatCsv.texte(commande.getNumero()));
            ecrireMeta(writer, "Date", FormatCsv.jour(commande.getDateCommande()));
            ecrireMeta(writer, "Fournisseur",
                    commande.getFournisseur() == null ? "" : FormatCsv.texte(commande.getFournisseur().getNom()));
            ecrireMeta(writer, "Statut",
                    commande.getStatut() == null ? "" : FormatCsv.texte(commande.getStatut().getLibelle()));
            ecrireMeta(writer, "Montant total", FormatCsv.montant(commande.getMontant()));
            writer.write(ExportCsvService.FIN_DE_LIGNE);
            ecrireLigneCsv(writer, COLONNES_DETAIL_EXPORT.stream().map(ColonneCsv::entete).toList());
            for (LigneCommande ligne : commande.getLignes()) {
                ecrireLigneCsv(writer, COLONNES_DETAIL_EXPORT.stream().map(c -> c.extraire(ligne)).toList());
            }
            writer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("Echec de l'ecriture de l'export CSV.", e);
        }
    }

    private void ecrireMeta(Writer writer, String libelle, String valeur) throws IOException {
        writer.write(ExportCsvService.echapper(libelle));
        writer.write(ExportCsvService.SEPARATEUR);
        writer.write(ExportCsvService.echapper(valeur == null ? "" : valeur));
        writer.write(ExportCsvService.FIN_DE_LIGNE);
    }

    private void ecrireLigneCsv(Writer writer, List<String> valeurs) throws IOException {
        for (int i = 0; i < valeurs.size(); i++) {
            if (i > 0) {
                writer.write(ExportCsvService.SEPARATEUR);
            }
            writer.write(ExportCsvService.echapper(valeurs.get(i)));
        }
        writer.write(ExportCsvService.FIN_DE_LIGNE);
    }

    public Commande detail(Long id) {
        return commandes.findDetailById(id)
                .orElseThrow(() -> new MetierException("Commande introuvable."));
    }

    public List<Fournisseur> fournisseursActifs() {
        return fournisseurs.findByArchiveFalseOrderByNomAsc();
    }

    public List<ProduitOption> produitsProposables(Long fournisseurId) {
        if (fournisseurId == null) {
            return List.of();
        }
        return produits.findByFournisseurIdAndArchiveFalseOrderByNomAsc(fournisseurId).stream()
                .map(CommandeService::versOption)
                .toList();
    }

    /**
     * En modification, un produit deja present dans la commande reste
     * selectionnable meme s'il a ete archive entre-temps (US-19).
     */
    public List<ProduitOption> produitsModifiables(Commande commande) {
        Set<Long> dejaCommandes = commande.getLignes().stream()
                .map(LigneCommande::getProduit)
                .filter(Objects::nonNull)
                .map(Produit::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        return produits.findByFournisseurIdOrderByNomAsc(commande.getFournisseur().getId()).stream()
                .filter(p -> !p.isArchive() || dejaCommandes.contains(p.getId()))
                .map(CommandeService::versOption)
                .toList();
    }

    private static ProduitOption versOption(Produit produit) {
        return new ProduitOption(produit.getId(), produit.getReference(),
                produit.getNom(), produit.getPrix());
    }

    @Transactional
    public Commande creer(CommandeForm form) {
        return creer(form, null);
    }

    @Transactional
    public Commande creer(CommandeForm form, String creePar) {
        Fournisseur fournisseur = fournisseurs.findById(form.getFournisseurId())
                .filter(f -> !f.isArchive())
                .orElseThrow(() -> new MetierException("Fournisseur introuvable ou archive."));

        List<LigneCommandeForm> lignesForm = form.getLignes() == null ? List.of() : form.getLignes();
        List<LigneCommandeForm> lignesRenseignees = lignesForm.stream()
                .filter(ligne -> ligne != null && !ligne.estVide())
                .toList();

        if (lignesRenseignees.isEmpty()) {
            throw new MetierException("Au moins une ligne est obligatoire.");
        }

        Commande commande = new Commande();
        commande.setNumero(genererNumero());
        commande.setFournisseur(fournisseur);
        commande.setDateCommande(LocalDate.now());
        commande.setStatut(StatutCommande.EN_ATTENTE);
        commande.setCreePar(creePar);

        for (LigneCommandeForm ligne : lignesRenseignees) {
            Produit produit = produitProposable(ligne.getProduitId(), fournisseur.getId(), null);
            commande.ajouterLigne(produit, ligne.getQuantite(), ligne.getPrixUnitaire());
        }

        commande.recalculerMontant();
        return commandes.saveAndFlush(commande);
    }

    /**
     * Remplace les lignes d'une commande en attente puis recalcule son montant.
     * Les identifiants de lignes envoyes par le formulaire permettent de
     * conserver les lignes existantes ; les autres sont ajoutees ou supprimees.
     */
    @Transactional
    public Commande modifier(Long commandeId, CommandeForm form) {
        Commande commande = detail(commandeId);
        if (!commande.estModifiable()) {
            throw new MetierException(MESSAGE_NON_MODIFIABLE);
        }

        Long fournisseurId = commande.getFournisseur().getId();
        List<LigneCommandeForm> lignesForm = form.getLignes() == null ? List.of() : form.getLignes();
        List<LigneCommandeForm> lignesRenseignees = lignesForm.stream()
                .filter(ligne -> ligne != null && !ligne.estVide())
                .toList();

        if (lignesRenseignees.isEmpty()) {
            throw new MetierException("Au moins une ligne est obligatoire.");
        }

        Map<Long, LigneCommande> lignesExistantes = commande.getLignes().stream()
                .collect(Collectors.toMap(LigneCommande::getId, Function.identity()));
        Set<Long> identifiantsVus = new HashSet<>();
        List<LigneCommande> lignesConservees = new ArrayList<>();

        for (LigneCommandeForm ligneForm : lignesRenseignees) {
            LigneCommande ligneExistante = null;
            if (ligneForm.getId() != null) {
                ligneExistante = lignesExistantes.get(ligneForm.getId());
                if (ligneExistante == null || !identifiantsVus.add(ligneForm.getId())) {
                    throw new MetierException("Ligne de commande invalide.");
                }
            }

            Produit produitInitial = ligneExistante == null ? null : ligneExistante.getProduit();
            Produit produit = produitProposable(ligneForm.getProduitId(), fournisseurId, produitInitial);

            if (ligneExistante == null) {
                lignesConservees.add(commande.ajouterLigne(
                        produit, ligneForm.getQuantite(), ligneForm.getPrixUnitaire()));
            } else {
                ligneExistante.mettreAJour(
                        produit, ligneForm.getQuantite(), ligneForm.getPrixUnitaire());
                lignesConservees.add(ligneExistante);
            }
        }

        commande.getLignes().removeIf(ligne -> !lignesConservees.contains(ligne));
        commande.recalculerMontant();
        return commandes.saveAndFlush(commande);
    }

    @Transactional
    public Commande valider(Long id) {
        Commande commande = detail(id);
        if (!commande.estModifiable()) {
            throw new MetierException("Seule une commande en attente peut etre validee.");
        }
        commande.setStatut(StatutCommande.VALIDEE);
        return commandes.saveAndFlush(commande);
    }

    @Transactional
    public Commande receptionner(Long id, String utilisateur) {
        Commande commande = detail(id);
        if (commande.getStatut() != StatutCommande.VALIDEE) {
            throw new MetierException("Seule une commande validee peut etre receptionnee.");
        }
        String motif = "Reception commande " + commande.getNumero();
        for (LigneCommande ligne : commande.getLignes()) {
            Produit produit = ligne.getProduit();
            if (produit == null || produit.getId() == null) {
                throw new MetierException("Ligne de commande sans produit.");
            }
            Produit verrouille = produits.verrouiller(produit.getId())
                    .orElseThrow(() -> new MetierException("Produit introuvable."));
            int nouveauStock;
            try {
                nouveauStock = Math.addExact(verrouille.getStockActuel(), ligne.getQuantite());
            } catch (ArithmeticException e) {
                throw new MetierException("La quantité dépasse la capacité du stock.");
            }
            verrouille.setStockActuel(nouveauStock);
            mouvements.save(new MouvementStock(
                    verrouille, ligne.getQuantite(), "ENTREE", motif, utilisateur));
            alertes.verifier(verrouille);
        }
        commande.setStatut(StatutCommande.LIVREE);
        return commandes.saveAndFlush(commande);
    }

    @Transactional
    public Commande annuler(Long id, String motif) {
        Commande commande = detail(id);
        if (commande.getStatut() != StatutCommande.EN_ATTENTE
                && commande.getStatut() != StatutCommande.VALIDEE) {
            throw new MetierException("Seules les commandes en attente ou validees peuvent etre annulees.");
        }
        if (motif == null || motif.trim().isEmpty()) {
            throw new MetierException("Le motif d'annulation est obligatoire.");
        }
        String motifNettoye = motif.trim();
        if (motifNettoye.length() > 500) {
            throw new MetierException("Le motif d'annulation est limite a 500 caracteres.");
        }
        commande.setStatut(StatutCommande.ANNULEE);
        commande.setMotifAnnulation(motifNettoye);
        return commandes.saveAndFlush(commande);
    }

    private Produit produitProposable(Long produitId, Long fournisseurId, Produit produitInitial) {
        if (produitId == null) {
            throw new MetierException(PRODUIT_NON_PROPOSABLE);
        }
        Produit produit = produits.findByIdAndFournisseurId(produitId, fournisseurId)
                .orElseThrow(() -> new MetierException(PRODUIT_NON_PROPOSABLE));

        boolean dejaUtilise = produitInitial != null
                && produitInitial.getId() != null
                && produitInitial.getId().equals(produit.getId());
        if (produit.isArchive() && !dejaUtilise) {
            throw new MetierException(PRODUIT_NON_PROPOSABLE);
        }
        return produit;
    }

    private String genererNumero() {
        String prefixe = "CMD-" + LocalDate.now().getYear() + "-";
        long rang = commandes.count() + 1;
        String numero;
        do {
            numero = prefixe + "%04d".formatted(rang++);
        } while (commandes.existsByNumero(numero));
        return numero;
    }
}
