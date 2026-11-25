package ma.isga.stockflow;

import ma.isga.stockflow.model.JournalExport;
import ma.isga.stockflow.repository.JournalExportRepository;
import ma.isga.stockflow.service.JournalExportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@SpringBootTest
@Transactional
class JournalExportServiceTest {

    @Autowired private JournalExportService service;
    @Autowired private JournalExportRepository repository;

    @Test
    @DisplayName("Chaque trace contient l'utilisateur, la date, le module et le nombre de lignes")
    void enregistrer() {
        repository.deleteAll();
        LocalDateTime avant = LocalDateTime.now();

        JournalExport trace = service.enregistrer("salma@stockflow.ma", "produits", 17);

        assertThat(trace.getId()).isNotNull();
        assertThat(trace.getUtilisateur()).isEqualTo("salma@stockflow.ma");
        assertThat(trace.getModule()).isEqualTo("produits");
        assertThat(trace.getNombreLignes()).isEqualTo(17);
        assertThat(trace.getDate()).isBetween(avant, LocalDateTime.now());
    }

    @Test
    @DisplayName("La consultation retourne les exports du plus recent au plus ancien")
    void listerDuPlusRecent() {
        repository.deleteAll();
        LocalDateTime maintenant = LocalDateTime.now();
        repository.save(new JournalExport("ancien@stockflow.ma", maintenant.minusDays(2), "produits", 3));
        repository.save(new JournalExport("recent@stockflow.ma", maintenant.minusDays(1), "commandes", 5));

        Page<JournalExport> page = service.lister(0);

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(JournalExport::getUtilisateur)
                .containsExactly("recent@stockflow.ma", "ancien@stockflow.ma");
    }

    @Test
    @DisplayName("La purge supprime les traces de plus de 12 mois et conserve les autres")
    void purgerApresDouzeMois() {
        repository.deleteAll();
        LocalDateTime maintenant = LocalDateTime.of(2026, 11, 20, 12, 0);
        repository.save(new JournalExport("tropancien@stockflow.ma",
                maintenant.minusMonths(12).minusSeconds(1), "produits", 1));
        repository.save(new JournalExport("limite@stockflow.ma",
                maintenant.minusMonths(12).plusSeconds(1), "produits", 2));

        int supprimes = service.purger(maintenant);

        assertThat(supprimes).isEqualTo(1);
        assertThat(repository.findAll()).extracting(JournalExport::getUtilisateur)
                .containsExactly("limite@stockflow.ma");
    }
}
