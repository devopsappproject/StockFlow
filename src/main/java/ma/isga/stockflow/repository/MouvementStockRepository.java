package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.MouvementStock;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long> {

    /**
     * Les mouvements les plus recents, pour le tableau de bord (SAD-28).
     *
     * <p>Le produit est charge avec la requete : chaque ligne affichee lit son
     * nom, ce qui provoquerait sinon une requete par mouvement (N+1).</p>
     */
    @EntityGraph(attributePaths = {"produit"})
    @Query("select m from MouvementStock m order by m.date desc, m.id desc")
    List<MouvementStock> derniers(Pageable pageable);

    /**
     * Les sorties de stock depuis une date, produit inclus (SAD-28).
     *
     * <p>Sert a la fois au classement des produits les plus vendus et aux
     * statistiques de marge : une seule requete alimente les deux, l'agregation
     * par jour, mois et annee etant faite en Java. Ce choix evite les fonctions
     * de date propres a chaque SGBD et garde le code portable entre PostgreSQL
     * et la base H2 des tests. Si le volume de mouvements devenait important,
     * c'est ici qu'il faudrait passer a une agregation SQL.</p>
     */
    @EntityGraph(attributePaths = {"produit"})
    @Query("""
            select m from MouvementStock m
            where m.type = 'SORTIE' and m.date >= :depuis
            order by m.date desc
            """)
    List<MouvementStock> sortiesDepuis(@Param("depuis") Instant depuis);
}
