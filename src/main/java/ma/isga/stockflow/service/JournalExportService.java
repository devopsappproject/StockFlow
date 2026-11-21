package ma.isga.stockflow.service;

import ma.isga.stockflow.model.JournalExport;
import ma.isga.stockflow.repository.JournalExportRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class JournalExportService {

    public static final int MOIS_CONSERVATION = 12;

    private static final int TAILLE_PAGE = 30;

    private final JournalExportRepository repository;

    public JournalExportService(JournalExportRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public JournalExport enregistrer(String utilisateur, String module, int nombreLignes) {
        return repository.save(new JournalExport(utilisateur, LocalDateTime.now(), module, nombreLignes));
    }

    @Transactional(readOnly = true)
    public Page<JournalExport> lister(int page) {
        return repository.findAll(PageRequest.of(Math.max(0, page), TAILLE_PAGE,
                Sort.by(Sort.Direction.DESC, "date", "id")));
    }

    public LocalDateTime limiteConservation(LocalDateTime maintenant) {
        return maintenant.minusMonths(MOIS_CONSERVATION);
    }

    @Transactional
    public int purger() {
        return purger(LocalDateTime.now());
    }

    @Transactional
    public int purger(LocalDateTime maintenant) {
        return repository.deleteByDateBefore(limiteConservation(maintenant));
    }
}
