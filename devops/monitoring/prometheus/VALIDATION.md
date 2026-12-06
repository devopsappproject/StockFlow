# SAD-62 — Résultats du 6 décembre 2026

Branche `feature/sad-62-prometheus-monitoring`, base `origin/main` a983a69.

- Socle relu : Actuator, Micrometer Prometheus, histogrammes HTTP et tags application.
- Kubernetes relu : namespace stockflow, pods app=stockflow, port nommé http,
  ServiceMonitor optionnel non inclus dans le kustomize de l'application.
- Deux configurations Prometheus : Compose et découverte Kubernetes par pod.
- Cinq recording rules et cinq alerting rules, validées avec promtool 3.7.3.
- Onze groupes de tests synthétiques, 23 vérifications d'alertes plus une
  vérification numérique de PromQL : succès.
- Compose config : valide ; image StockFlow construite depuis main : succès.
- `kubectl kustomize` : les huit ressources de supervision sont générées.
- Recette Docker isolée : application localhost:8098, PostgreSQL localhost:5548,
  Prometheus localhost:9091. Aucun autre projet Docker n'a été arrêté.
- `/actuator/prometheus` : HTTP 200 sans session ; métriques HTTP avec buckets,
  JVM et CPU présentes. Les dix règles sont chargées et s'évaluent sans erreur.
- Chrome : cible stockflow UP, requête `up{job="stockflow"}` = 1.
- Panne réelle : arrêt de stockflow-sad62-app ; up=0, puis
  StockFlowUnavailable firing après une minute (observé dans Chrome).
- Rétablissement réel : redémarrage du service app via Compose ; up=1 puis
  aucune alerte pending/firing. Chrome confirme `inactive (5)`.
- Requêtes après trafic : débit ~0,12 req/s, p95 ~0,008 s, heap ~37 %.
  Ces valeurs sont ponctuelles ; elles ne constituent pas un test de charge.
- `git diff --check` : succès. Fichiers UTF-8 vérifiés.

## Limite

Aucun contexte Kubernetes n'est configuré et Minikube n'est pas installé sur ce
poste. La tentative de téléchargement/exécution de Minikube a été rejetée par
la revue automatique avec le seul motif « blocked by policy ».
La découverte de replicas/HPA et la PVC ne sont donc pas validées sur un cluster
réel. Le rendu Kustomize ne remplace pas cette recette. Le guide fournit les
commandes pour la réaliser sur le cluster SAD-60.

Les tableaux de bord et notifications Grafana restent dans SAD-63. Aucun push
ni changement de statut Jira n'a été effectué pour cette branche.
