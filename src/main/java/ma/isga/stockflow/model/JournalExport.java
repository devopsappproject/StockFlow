package ma.isga.stockflow.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "journal_export", indexes = @Index(name = "idx_journal_export_date", columnList = "date"))
public class JournalExport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_journal_export")
    private Long id;

    @Column(nullable = false, length = 150)
    private String utilisateur;

    @Column(nullable = false)
    private LocalDateTime date;

    @Column(nullable = false, length = 100)
    private String module;

    @Column(name = "nombre_lignes", nullable = false)
    private int nombreLignes;

    protected JournalExport() {
    }

    public JournalExport(String utilisateur, LocalDateTime date, String module, int nombreLignes) {
        this.utilisateur = nettoyer(utilisateur, 150, "inconnu");
        this.date = date == null ? LocalDateTime.now() : date;
        this.module = nettoyer(module, 100, "export");
        this.nombreLignes = Math.max(0, nombreLignes);
    }

    private static String nettoyer(String valeur, int taille, String defaut) {
        if (valeur == null || valeur.isBlank()) {
            return defaut;
        }
        String nettoyee = valeur.trim();
        return nettoyee.length() > taille ? nettoyee.substring(0, taille) : nettoyee;
    }

    public Long getId() { return id; }

    public String getUtilisateur() { return utilisateur; }

    public LocalDateTime getDate() { return date; }

    public String getModule() { return module; }

    public int getNombreLignes() { return nombreLignes; }
}
