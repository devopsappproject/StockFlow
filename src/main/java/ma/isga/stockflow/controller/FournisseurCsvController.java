package ma.isga.stockflow.controller;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;
import ma.isga.stockflow.model.Fournisseur;
import ma.isga.stockflow.repository.FournisseurRepository;
import ma.isga.stockflow.service.export.ColonneCsv;
import ma.isga.stockflow.service.export.ExportCsvService;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@PreAuthorize("hasAnyRole('ADMINISTRATEUR', 'GESTIONNAIRE')")
public class FournisseurCsvController {
    private final FournisseurRepository fournisseurs;
    private final ExportCsvService csv;

    public FournisseurCsvController(FournisseurRepository fournisseurs, ExportCsvService csv) {
        this.fournisseurs = fournisseurs;
        this.csv = csv;
    }

    @GetMapping("/fournisseurs/export")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exporter(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "asc") String ordre) {
        var direction = "desc".equals(ordre) ? Sort.Direction.DESC : Sort.Direction.ASC;
        var lignes = fournisseurs.findByNomContainingIgnoreCase(q.trim(), Sort.by(direction, "nom").and(Sort.by("id")));
        List<ColonneCsv<Fournisseur>> colonnes = List.of(
                ColonneCsv.de("Nom", Fournisseur::getNom),
                ColonneCsv.de("Contact", Fournisseur::getContact),
                ColonneCsv.de("Email", Fournisseur::getEmail),
                ColonneCsv.de("Téléphone", Fournisseur::getTelephone),
                ColonneCsv.de("Adresse", Fournisseur::getAdresse),
                ColonneCsv.de("Statut", f -> f.isArchive() ? "Archivé" : "Actif"));
        var sortie = new ByteArrayOutputStream();
        csv.ecrire(lignes, colonnes, sortie);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, csv.typeContenu())
                .header(HttpHeaders.CONTENT_DISPOSITION, csv.enteteContentDisposition(csv.nomFichier("fournisseurs")))
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(sortie.toByteArray());
    }
}
