package ma.isga.stockflow.service;

/** Émis dans la transaction après chaque sortie pour le module d’alertes. */
public record SeuilStockVerifie(Long produitId, int stockActuel, int seuil, boolean sousSeuil) {}
