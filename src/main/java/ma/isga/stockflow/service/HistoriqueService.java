package ma.isga.stockflow.service;

import jakarta.persistence.criteria.Predicate;

import ma.isga.stockflow.model.MouvementStock;
import ma.isga.stockflow.repository.MouvementStockRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;

@Service
public class HistoriqueService {
    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private final MouvementStockRepository mouvements;

    public HistoriqueService(MouvementStockRepository mouvements) {
        this.mouvements = mouvements;
    }

    @Transactional(readOnly = true)
    public Page<MouvementStock> rechercher(
            Long produitId,
            String type,
            LocalDate debut,
            LocalDate fin,
            String utilisateur,
            int page) {
        if (debut != null && fin != null && debut.isAfter(fin))
            throw new MetierException("La date de debut doit preceder la date de fin.");
        return mouvements.findAll(
                (root, query, cb) -> {
                    var filtres = new ArrayList<Predicate>();
                    if (produitId != null)
                        filtres.add(cb.equal(root.get("produit").get("id"), produitId));
                    if (type != null && !type.isBlank())
                        filtres.add(cb.equal(root.get("type"), type));
                    if (utilisateur != null && !utilisateur.isBlank())
                        filtres.add(cb.equal(root.get("utilisateur"), utilisateur.trim()));
                    if (debut != null)
                        filtres.add(
                                cb.greaterThanOrEqualTo(
                                        root.get("date"), debut.atStartOfDay(ZONE).toInstant()));
                    if (fin != null)
                        filtres.add(
                                cb.lessThan(
                                        root.get("date"),
                                        fin.plusDays(1).atStartOfDay(ZONE).toInstant()));
                    return cb.and(filtres.toArray(Predicate[]::new));
                },
                PageRequest.of(Math.max(0, page), 30, Sort.by(Sort.Direction.DESC, "date", "id")));
    }
}
