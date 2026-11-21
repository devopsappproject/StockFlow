package ma.isga.stockflow.config;

import ma.isga.stockflow.service.AlerteStockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Remet les alertes de stock en accord avec le catalogue au demarrage (SAD-48).
 *
 * <p>Les alertes sont normalement levees et resolues au fil de l'eau, par
 * {@link AlerteStockService#verifier}. Cette reconciliation rattrape ce que
 * l'application n'a pas pu voir : les produits deja sous leur seuil avant la
 * mise en service du module, et les lignes inserees directement en base.</p>
 *
 * <p>C'est un filet de securite au cout negligeable : sur une base coherente
 * elle ne fait que deux lectures et n'ecrit rien. Le bilan n'est journalise
 * que lorsqu'il y a eu quelque chose a corriger, pour qu'une ligne dans les
 * logs signale un vrai ecart.</p>
 *
 * <p>Elle ecoute {@link ApplicationReadyEvent} plutot que d'implementer
 * {@code ApplicationRunner} : cet evenement est publie une fois tous les
 * runners termines, donc apres {@link InitialisationDonnees}, dont le jeu de
 * donnees de demonstration doit exister avant d'etre reconcilie.</p>
 */
@Component
public class ReconciliationAlertes {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationAlertes.class);

    private final AlerteStockService alertes;

    public ReconciliationAlertes(AlerteStockService alertes) {
        this.alertes = alertes;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void reconcilierAuDemarrage() {
        AlerteStockService.Bilan bilan = alertes.reconcilier();

        if (!bilan.estVide()) {
            log.info("Alertes de stock reconciliees au demarrage : {} levee(s), {} resolue(s).",
                    bilan.levees(), bilan.resolues());
        }
    }
}
