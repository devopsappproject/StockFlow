# SAD-56 / TEST-02 — Stock et alertes

Branche : `feature/sad-56-stock-alerts-quality`, issue de `main` b174687.

## Tests

Les scénarios existants de `main` sont conservés. La branche distante
`test/scenarios-complets` citée par Jira est absente du dépôt au 24 novembre 2026.

- `MouvementStockReglesTest` : entrée, sortie jusqu'à zéro, stock insuffisant,
  quantités nulles/négatives, motif obligatoire et longueur, dépassement entier,
  produit archivé/inexistant, métadonnées et appel du contrôle des alertes.
- `AlerteSeuilReglesTest` : seuil inclusif (`stock <= seuil`), rupture,
  création, mise à jour sans doublon, résolution des doublons, réapprovisionnement,
  archivage et produit non persisté. Mockito, sans contexte Spring ni base.
- `MouvementStockTest` : cycle entrée/sortie, formulaires et validations serveur,
  déclenchement, résolution après réapprovisionnement et nouvelle alerte.
- `HistoriqueWebTest` : filtres combinés produit/type/date/utilisateur, ordre
  chronologique décroissant, période invalide et accès authentifié en lecture seule.
- `AlerteDeclenchementTest` : création, changement de seuil, réconciliation,
  idempotence, doublons, archivage et réactivation.
- `ExportAlertesWebTest` : colonnes, filtres actives/résolues, BOM UTF-8,
  accents et en-têtes de téléchargement.

Commandes (Java 21) :

```sh
mvn -B -ntp test -Dgroups=unitaire -Dtest=MouvementStockReglesTest,AlerteSeuilReglesTest -DfailIfNoTests=true
mvn -B -ntp verify -Dgroups=integration -Dtest=MouvementStockTest,HistoriqueWebTest,AlerteDeclenchementTest,ExportAlertesWebTest -DfailIfNoTests=true
mvn -B -ntp verify
```

Les tests Spring utilisent exclusivement la configuration H2 de
`src/test/resources/application.properties`. Aucun secret de recette n'est injecté
aux jobs de tests. Chaque classe de ce lot porte son tag JUnit.

## Correction fonctionnelle

Le motif est maintenant obligatoire côté service et formulaire. Une valeur
absente, nulle ou blanche produit une erreur métier, sans modifier le stock.
Le motif est limité à 500 caractères et conservé sans espaces extérieurs.

## Pipeline et dépendance TEST-00

`.github/workflows/qualite-stock-alertes.yml` contient les jobs unitaires et
intégration successifs, les filtres de chemins, les branches main/develop et
l'archivage des rapports même en cas d'échec. Les sélections de classes empêchent
l'exécution des tests des autres lots et une sélection vide fait échouer Maven.

**Le déploiement n'est pas implémenté ni validé.** TEST-00 (SAD-54) est en revue
sur Jira ; son modèle `qualite-commandes-pilotage.yml` est absent de `main` et des
PR ouvertes lors de la vérification. Les workflows actuellement présents sont
`ci.yml` (Maven global) et `blitz-cloud.yml` (construction déclenchée par Blitz).
Leur présence ne prouve pas la désactivation du déploiement direct côté Blitz.

À reprendre du modèle de Salah avant de déclarer TEST-02 terminé :

1. Job `deploiement-recette`, après les deux tests, uniquement sur push main/develop.
2. Concurrence de job `stockflow-recette-blitz`, sans annuler le déploiement en cours.
3. Déploiement de la révision testée, attente de sa construction et de sa mise en ligne.
4. `/login` doit répondre 200 après cette mise en ligne, avec délai de réveil ;
   un 200 de l'ancienne version ne suffit pas.
5. Échec et procédure de restauration manuelle de la version précédente dans le
   résumé si le contrôle échoue ; URL publique affichée dans le résumé.
6. Vérification par le responsable TEST-00 du branchement PostgreSQL managé,
   des secrets GitHub et de la désactivation des déploiements directs Blitz.

Ne pas remplacer le modèle partagé par une API supposée ou afficher les secrets.
Le Dockerfile existant conserve son utilisateur non-root, son port 8080 et
`-Xmx256m`. Les workflows des autres membres restent sous leur responsabilité.

## Vérification dans Chrome (24 novembre 2026)

Instance locale H2 isolée sur http://127.0.0.1:8095, compte gestionnaire de test.
Motif vide bloqué par le navigateur ; entrée 16 sur Cable HDMI : stock 0 → 16 ;
sortie 17 refusée avec conservation des champs et stock inchangé ; sortie 1
acceptée : stock 15, nouvelle alerte active au seuil 15. L'ancienne alerte reste
résolue avec date et instantané stock 0. Historique : SORTIE avant ENTREE, motif
`Réception été SAD-56` intact, filtre SORTIE + utilisateur donne une seule ligne,
période inversée affiche une erreur et réinitialisation réaffiche les deux lignes.
Export des résolues téléchargé depuis l'interface : BOM UTF-8, 7 colonnes,
une seule alerte REF-008 résolue. Cette recette locale ne valide pas blitz.cloud.

## Résultats de validation

- `mvn -B -ntp verify` : **273 tests, 0 échec, 0 erreur**, après les dernières modifications.
- Sélection intégration du workflow : **34 tests**, succès.
- Sélection unitaire : **17 tests**, succès.
- `actionlint` 1.7.12 : workflow valide, sans diagnostic.
- `docker build -t stockflow:sad-56 .` : succès. Vérification de l'image :
  utilisateur UID 100 (stockflow), GID 101, et entrée Java avec `-Xmx256m`.
- `git diff --check` : aucun défaut d'espacement.

Les jobs n'ont pas encore été exécutés sur GitHub Actions. Aucun push ni
déploiement partagé n'a été effectué pour SAD-56.
