# SAD-62 — Supervision Prometheus

## Périmètre

Le socle SAD-59 fournit Actuator, le registre Micrometer, le tag
`application="stockflow"` et les histogrammes HTTP. SAD-60 fournit les pods
`app=stockflow`, le port nommé `http` (8080) et les annotations de scrape.
Cette configuration les réutilise sans modifier les fonctions de l'application.

Deux modes utilisent les **mêmes règles** : Compose pour la recette locale,
Kubernetes pour Minikube. Prometheus est en version 3.7.3, conserve au plus
7 jours / 512 Mo de séries et utilise un volume persistant.

## Docker Compose

Depuis la racine du dépôt (Docker démarré, ports de l'application disponibles) :

```powershell
docker compose -f compose.yaml -f compose.monitoring.yaml up -d --build
```

- Application : http://localhost:8080
- Prometheus : http://localhost:9091 (lié uniquement à 127.0.0.1)
- Cibles : http://localhost:9091/targets
- Règles et alertes : http://localhost:9091/alerts

Le job `stockflow` collecte `app:8080/actuator/prometheus` toutes les 15 s.
Les labels stables sont `job`, `instance`, `namespace`, `pod`, plus le tag
Micrometer `application`. Envoyer quelques requêtes vers `/login` pour initialiser
les séries HTTP ; une métrique HTTP absente avant tout trafic est normale.

Arrêt sans effacer les volumes :

```powershell
docker compose -f compose.yaml -f compose.monitoring.yaml down
```

## Kubernetes / Minikube

Prérequis : application SAD-60 déployée (`kubectl apply -k kubernetes/`), namespace
`stockflow`, stockage dynamique Minikube. Les ressources de supervision sont
séparées pour laisser le déploiement de l'application fonctionner seul.

```powershell
kubectl apply -k devops/monitoring/prometheus/
kubectl -n stockflow rollout status deploy/stockflow-prometheus --timeout=180s
kubectl -n stockflow port-forward svc/stockflow-prometheus 9091:9090
```

Prometheus utilise la découverte Kubernetes `role: pod` dans le seul namespace
`stockflow`. Le Role autorise uniquement `get/list/watch` sur les pods, sans accès
aux Secrets ni ClusterRole. Le filtrage conserve `app=stockflow`, le conteneur
`stockflow`, le port `http`, l'annotation de scrape et les pods `Running`.
Les pods non Ready mais Running restent observés pour détecter une panne.
Chaque replica est collectée séparément, y compris lors du scaling/rolling update.
On ne scrape pas le Service équilibré qui mélangerait les compteurs des replicas.

Le Service `stockflow-prometheus:9090` est ClusterIP. Pour Grafana (SAD-63),
utiliser `http://stockflow-prometheus.stockflow.svc.cluster.local:9090` depuis
le cluster, ou `http://prometheus:9090` dans le réseau Docker Compose.

**Choisir un mode de collecte.** Le ServiceMonitor `kubernetes/13-servicemonitor.yaml`
préexistant est destiné à Prometheus Operator ; il n'est pas utilisé ici.
Ne pas installer un deuxième scraper de ces mêmes pods avec les mêmes labels.
Aucun Helm/Operator/CRD supplémentaire n'est requis par cette solution.

La génération des ConfigMaps inclut un hash dans leur nom : après modification
appliquer de nouveau le kustomize pour déclencher le rollout de Prometheus.
La PVC reste identique. Pour supprimer seulement la supervision :
`kubectl delete -k devops/monitoring/prometheus/` (cette commande supprime aussi
la PVC de supervision ; ne pas l'utiliser pour une simple mise à jour).

## PromQL pour vérifier et préparer Grafana

Sélectionner Table pour les valeurs et Graph pour les séries temporelles.
Les taux et p95 nécessitent du trafic et plusieurs collectes ; ils ne doivent
pas être remplacés par zéro quand aucune observation n'est disponible.

```promql
# Santé par replica : 1 joignable, 0 collecte en échec
up{job="stockflow"}

# Nombre de replicas collectées / joignables
count(up{job="stockflow"})
sum(up{job="stockflow"})

# Débit HTTP métier/connexion, hors probes Actuator (requêtes/s)
stockflow:http_requests:rate5m

# Pourcentage de 5xx
100 * stockflow:http_error_ratio:rate5m

# Latence p95 agrégée entre replicas (secondes)
stockflow:http_latency:p95_5m

# Heap JVM par replica (pourcentage)
100 * stockflow:jvm_heap:ratio

# CPU du processus JVM par replica, de 0 à 1
process_cpu_usage{job="stockflow"}

# Taux de pauses GC (secondes de pause par seconde)
sum by (instance, pod) (rate(jvm_gc_pause_seconds_sum{job="stockflow"}[5m]))
```

Ces métriques CPU sont celles de la JVM ; elles ne remplacent pas metrics-server
pour le HPA ni kube-state-metrics pour l'état désiré du Deployment/HPA.

## Alertes et seuils

| Alerte | Condition | Durée | Niveau |
|---|---|---|---|
| StockFlowUnavailable | aucune cible découverte ou aucune cible joignable | 1 min | critical |
| StockFlowPodDown | une cible découverte est injoignable | 2 min | warning |
| StockFlowHighErrorRate | 5xx > 5 %, débit >= 1 req/s | 2 min | warning |
| StockFlowHighLatency | p95 > 1 s, débit >= 1 req/s | 5 min | warning |
| StockFlowHeapPressure | heap > 85 % par replica | 5 min | warning |

Les fenêtres HTTP sont de 5 minutes, les évaluations toutes les 15 s.
Le plancher de trafic évite d'alerter pour une seule erreur isolée.
`pending` signifie que la condition est vraie mais que la durée n'est pas écoulée ;
`firing` signifie que l'alerte est déclenchée ; elle redevient inactive lorsque
la condition disparaît. Une cible supprimée par le HPA disparaît normalement ;
`StockFlowUnavailable` couvre aussi l'absence complète de cibles.

En cas d'indisponibilité : vérifier les targets, les pods, les logs de StockFlow,
la base PostgreSQL et le chemin Actuator. En cas de 5xx/latence : corréler la
charge et les logs. En cas de heap : vérifier les pauses GC et les limites JVM.
Les alertes sont visibles dans Prometheus ; l'envoi de notifications et les
tableaux de bord appartiennent à SAD-63 et ne sont pas configurés ici.

## Validation reproductible

```powershell
powershell -File scripts/check-prometheus.ps1
```

Le script contrôle les deux configurations avec promtool, les règles et les
scénarios synthétiques, puis rend les manifestes avec `kubectl kustomize` si
kubectl est disponible. Il ne modifie aucun cluster.

Les tests couvrent : panne et rétablissement, délai avant alerte, absence de cible,
un pod en panne pendant qu'un autre répond, 5xx soutenues, trafic faible,
exclusion des probes, pression heap et p95 élevé.

Recette manuelle, uniquement dans un environnement local de test :

1. Vérifier que `up{job="stockflow"}` vaut 1 et que les règles sont chargées.
2. Ouvrir `/login` plusieurs fois, vérifier le débit et les buckets HTTP.
3. Arrêter le conteneur **de test** de l'application ; après le prochain scrape,
   `up` passe à 0, puis l'alerte globale devient firing après 1 min.
4. Redémarrer ce même conteneur ; attendre le démarrage puis un scrape réussi,
   `up` revient à 1 et les alertes se résolvent.
5. Sur Minikube, faire le test HPA SAD-60 et comparer le nombre de cibles au nombre
   de pods Running exposant le port http. Vérifier l'absence de doublons.

Sources : [configuration Prometheus](https://prometheus.io/docs/prometheus/latest/configuration/configuration/),
[tests de règles](https://prometheus.io/docs/prometheus/latest/configuration/unit_testing_rules/).
