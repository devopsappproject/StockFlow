package ma.isga.stockflow.config;

import ma.isga.stockflow.service.JournalExportService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NettoyageJournalExport implements ApplicationRunner {

    private final JournalExportService service;

    public NettoyageJournalExport(JournalExportService service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        service.purger();
    }

    @Scheduled(cron = "0 0 3 * * *")
    public void purger() {
        service.purger();
    }
}
