package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Fournisseur;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FournisseurRepository extends JpaRepository<Fournisseur, Long> {}
