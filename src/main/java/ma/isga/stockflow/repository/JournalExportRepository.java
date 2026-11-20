package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.JournalExport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;

public interface JournalExportRepository extends JpaRepository<JournalExport, Long> {

    int deleteByDateBefore(LocalDateTime date);
}
