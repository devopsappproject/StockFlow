package ma.isga.stockflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.ArrayList;
import java.util.List;

public class CommandeForm {

    @NotNull(message = "Le fournisseur est obligatoire.")
    private Long fournisseurId;

    @Valid
    @NotEmpty(message = "Au moins une ligne est obligatoire.")
    private List<@Valid LigneCommandeForm> lignes = new ArrayList<>();

    public Long getFournisseurId() { return fournisseurId; }
    public void setFournisseurId(Long fournisseurId) { this.fournisseurId = fournisseurId; }

    public List<LigneCommandeForm> getLignes() { return lignes; }
    public void setLignes(List<LigneCommandeForm> lignes) { this.lignes = lignes; }
}
