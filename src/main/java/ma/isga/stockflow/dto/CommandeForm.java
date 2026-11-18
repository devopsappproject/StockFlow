package ma.isga.stockflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import ma.isga.stockflow.model.Commande;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class CommandeForm {

    @NotNull(message = "Le fournisseur est obligatoire.")
    private Long fournisseurId;

    @Valid
    @NotEmpty(message = "Au moins une ligne est obligatoire.")
    private List<@Valid LigneCommandeForm> lignes = new ArrayList<>();

    public static CommandeForm depuis(Commande commande) {
        CommandeForm form = new CommandeForm();
        form.fournisseurId = commande.getFournisseur().getId();
        form.lignes = commande.getLignes().stream()
                .map(LigneCommandeForm::depuis)
                .collect(Collectors.toCollection(ArrayList::new));
        return form;
    }

    public Long getFournisseurId() { return fournisseurId; }
    public void setFournisseurId(Long fournisseurId) { this.fournisseurId = fournisseurId; }

    public List<LigneCommandeForm> getLignes() { return lignes; }
    public void setLignes(List<LigneCommandeForm> lignes) { this.lignes = lignes; }
}
