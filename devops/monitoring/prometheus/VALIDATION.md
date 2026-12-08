# SAD-62 / S3-03 — Bilan de recette

Date : 6 décembre 2026. Responsable : Anass.
Branche : `feature/s3-03-prometheus`.
Référence suivie : `S3-03-anass-prometheus.md` fourni par l'équipe.

## Conformité

- `devops/monitoring/compose.yaml` partagé avec S3-04 créé ; seul Prometheus démarré.
- Image Prometheus 2.55.1, port 9090, lifecycle activé, volume `prometheus_data`.
- `prometheus.yml` : cible `host.docker.internal:8080`, scrape et évaluation 15 s.
- `rules/stockflow-alerts.yml` : les cinq noms, expressions, seuils, durées,
  niveaux et annotations du document sont repris sans modification.
- Comparaison YAML automatisée avec le document : succès. Seul écart Compose :
  publication des ports liée à 127.0.0.1 pour rester sur le poste local.
- Aucun changement des fonctionnalités, de l'authentification ni des manifestes
  Kubernetes existants ; Grafana/renderer laissés à S3-04.

## Environnement de recette

Apache utilise déjà 8080 sur ce poste. La cible versionnée reste 8080 ; un
**override de recette non versionné** utilise StockFlow sur localhost:8098 et
`host.docker.internal:8098`. L'application et PostgreSQL appartiennent au projet
Docker isolé `stockflow-sad62` (DB 5548). Le monitoring est dans
`stockflow-monitoring-sad62`. Le service d'un autre projet n'a pas été arrêté.
La DB de test a été restaurée et l'application est à nouveau joignable.

Un gestionnaire dédié à cette DB de test permet des requêtes authentifiées vers
`/produits`. Une session anonyme ne suffirait pas : elle est redirigée vers login
et ne teste pas la disponibilité DB. Aucun identifiant sensible ni cookie n'est
inclus dans les preuves.

## Scénarios joués

| Scénario | Résultat observé | Preuve principale |
|---|---|---|
| SC-03.1 Cible UP | Prometheus prêt, `up=1`, cible UP dans le navigateur | 01, 02, 03 et captures targets |
| SC-03.2 Débit | trafic authentifié observé, environ 14,65 req/s sur 1 min | 03b-request-rate.json |
| SC-03.3 p95 | secondes mesurées et graphe consulté ; environ 30 ms après récupération | 08-latency-p95.json et capture p95 |
| SC-03.4 5xx | compteur HTTP 500 positif pendant panne DB | 07-errors-5xx.json |
| SC-03.5 Heap | ratio observé environ 0,195 (19,5 %) | 08c-heap.json |
| SC-03.6 Indisponibilité | StockFlowDown pending puis firing, puis inactive après redémarrage | 05a, 05, 06 et capture firing |
| SC-03.7 Erreurs DB | 333 réponses HTTP 500 constatées ; HighErrorRate firing après 5 min réelles, puis inactive après retour DB | 07a, 07, 07b et graphe historique ALERTS |
| SC-03.8 Latence | HighLatencyP95 également firing pendant l'incident (p95 ~2,13 s) ; retour ~30 ms | 07 (annotation de l'alerte), 08 et graphe p95 |
| SC-03.9 Trafic | script S3-01, 20 workers, 60 s, 108 000 appels ; taux sur 5 min observé ~582 req/s | 10-load-test.txt, 10b-traffic-rate.json |
| SC-03.10 promtool | configuration valide, SUCCESS: 5 rules found ; neuf groupes unitaires, 17 vérifications d'alertes et un contrôle numérique PromQL : succès | 09-promtool-check.txt |
| SC-03.11 Reload/persistance | reload HTTP 200, restart réussi, même série à l'horodatage antérieur toujours présente | 11-reload-persistence.json |

Pendant SC-03.7, HighErrorRate a observé environ 91 % de 5xx. Le document demande
un taux >5 % pendant 5 min ; la durée n'a pas été raccourcie. Le timestamp de la
requête et `activeAt` dans la preuve confirment au moins 300 secondes.

Après le test de charge court, HighRequestRate a été observée pending. Le taux
>100 req/s a été atteint, mais un firing réel de cette alerte pendant la recette
n'est pas revendiqué : le `for: 5m` doit aussi être satisfait. Son déclenchement
et sa limite exacte sont validés par promtool. HighHeapUsage n'a pas été
provoquée sur la JVM réelle ; le seuil 85 %, le déclenchement et la résolution
sont couverts par les tests synthétiques.

## Preuves et reproductibilité

Preuves : `docs/sprint3/S3-03/preuves/` (ignoré par Git selon la convention existante),
livrées également dans l'archive de la session. Les captures proviennent de
l'interface réelle Prometheus 2.55.1 ; les réponses API brutes sont conservées.
Chrome n'étant pas connecté lors de cette recette, l'interface a été testée avec
le navigateur intégré.

Commandes et scripts : voir [README](README.md), `scripts/check-prometheus.ps1`,
`scripts/test-prometheus-incidents.py` et `scripts/check-prometheus-persistence.py`.
Le script d'incidents restaure les services stoppés dans un `finally` si une
étape échoue. L'opt-in incidents et des URLs locales sont obligatoires.

## DoD

- [x] Prometheus démarré et cible UP.
- [x] Configuration et cinq règles conformes au document.
- [x] SC-03.1 à SC-03.11 joués et documentés, seuils conditionnels distingués.
- [x] StockFlowDown et HighErrorRate observées firing puis résolues.
- [x] promtool SUCCESS.
- [x] Preuves déposées et archive livrée.
