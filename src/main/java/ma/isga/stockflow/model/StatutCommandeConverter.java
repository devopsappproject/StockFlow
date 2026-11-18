package ma.isga.stockflow.model;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class StatutCommandeConverter implements AttributeConverter<StatutCommande, String> {

    @Override
    public String convertToDatabaseColumn(StatutCommande attribute) {
        return attribute == null ? null : attribute.name();
    }

    @Override
    public StatutCommande convertToEntityAttribute(String dbData) {
        if (dbData == null) {
            return null;
        }
        if ("CONFIRMEE".equals(dbData)) {
            return StatutCommande.VALIDEE;
        }
        return StatutCommande.valueOf(dbData);
    }
}
