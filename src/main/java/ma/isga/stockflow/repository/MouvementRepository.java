package ma.isga.stockflow.repository;

import ma.isga.stockflow.model.Mouvement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface MouvementRepository
        extends JpaRepository<Mouvement, Long>, JpaSpecificationExecutor<Mouvement> {}
