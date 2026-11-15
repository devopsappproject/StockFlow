package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Produit;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProduitRepository extends JpaRepository<Produit, Long> {
    java.util.List<Produit> findByFournisseurId(Long id);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Produit p where p.id = :id")
    java.util.Optional<Produit> verrouiller(
            @org.springframework.data.repository.query.Param("id") Long id);
}
