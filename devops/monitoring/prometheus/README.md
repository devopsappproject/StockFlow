# S3-03 / SAD-62 — Supervision Prometheus (Anass)

Branche : `feature/s3-03-prometheus`.
Référence : `S3-03-anass-prometheus.md` transmis par l'équipe.

## Démarrage

StockFlow doit être démarrée sur http://localhost:8080 avec Actuator et Micrometer
fournis par S3-00. Depuis la racine du dépôt :

```powershell
docker compose -f devops/monitoring/compose.yaml up -d prometheus
powershell -File scripts/check-prometheus.ps1
```

Prometheus : http://localhost:9090 ; cibles : `/targets` ; règles : `/rules` ;
alertes : `/alerts` ; graphiques : `/graph`.
La version 2.55.1, le chemin `/actuator/prometheus`, le job `stockflow`, le tag
`application=stockflow` et l'intervalle de 15 s suivent le document fourni.
La cible est `host.docker.internal:8080`, avec `extra_hosts: host-gateway` pour Linux.
Le volume `prometheus_data` conserve les séries après un redémarrage.

Le fichier Compose est partagé avec S3-04 et déclare également Grafana et renderer.
**Démarrer seulement le service `prometheus` pour S3-03.** Les autres services et
leurs provisionings appartiennent à Rugal. Les ports sont liés à `127.0.0.1`
pour cette démonstration locale. Les identifiants et le jeton de rendu du modèle
sont des valeurs de démonstration à remplacer avant tout usage partagé.

## Les cinq alertes

| Nom | Condition | Durée | Niveau |
|---|---|---|---|
| StockFlowDown | `up{job="stockflow"} == 0` | 1 min | critical |
| HighErrorRate | 5xx / total > 5 % sur 5 min | 5 min | warning |
| HighLatencyP95 | p95 > 0,5 s sur 5 min | 5 min | warning |
| HighRequestRate | débit > 100 req/s sur 5 min | 5 min | info |
| HighHeapUsage | heap utilisée / heap maximale > 85 % | 5 min | warning |

Les noms, expressions, seuils, durées et annotations sont ceux du document.
Les règles se trouvent dans `rules/stockflow-alerts.yml`. Une condition vraie
passe `pending`, puis `firing` après la durée `for:`. Une condition redevenue
fausse repasse inactive à l'évaluation suivante. Le taux sur 5 min peut demander
plusieurs minutes pour revenir sous le seuil après une panne.

Les notifications et dashboards sont dans S3-04 ; Prometheus affiche ici les
alertes et leurs états. La configuration ne dépend ni de Minikube ni d'Operator.

## PromQL (SC-03.1 à SC-03.5)

```promql
up{job="stockflow"}

sum(rate(http_server_requests_seconds_count{job="stockflow"}[1m]))

histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{job="stockflow"}[5m])))

sum(rate(http_server_requests_seconds_count{job="stockflow",status=~"5.."}[5m]))

sum(jvm_memory_used_bytes{job="stockflow",area="heap"}) / sum(jvm_memory_max_bytes{job="stockflow",area="heap"})
```

Envoyer des requêtes et attendre plusieurs scrapes. Avant la première réponse 5xx,
la série d'erreurs peut être absente : cela ne signifie pas une panne de collecte.
Pour afficher zéro dans un graphe sans changer l'alerte :
`sum(rate(http_server_requests_seconds_count{job="stockflow",status=~"5.."}[5m])) or vector(0)`.
Sans trafic observé, p95 peut être NaN : ne pas l'interpréter comme une latence nulle.

## Recette et incidents (SC-03.6 à SC-03.9)

Utiliser uniquement une application et une DB Docker **isolées de test**.
Ne pas arrêter une base partagée. Le script ci-dessous demande un projet Compose
explicite, des fichiers Compose explicites, des URLs locales et un opt-in incidents.
Il restaure app/DB dans un `finally` si une étape échoue.

Un utilisateur gestionnaire de test doit déjà exister et pouvoir consulter
`/produits`, sans changement de mot de passe en attente. Aucun mot de passe
n'est stocké dans les fichiers de preuves.

```powershell
$env:STOCKFLOW_TEST_EMAIL = "<compte de test>"
$env:STOCKFLOW_TEST_PASSWORD = "<mot de passe de test>"
python -u scripts/test-prometheus-incidents.py --run-incidents `
  --project <projet-compose-isole> --compose-file compose.yaml `
  --app-service app --db-service db --output docs/sprint3/S3-03/preuves
```

Le script joue le cycle application arrêtée → StockFlowDown firing → redémarrage
et résolution. Il se reconnecte ensuite, maintient un trafic authentifié vers
`/produits`, arrête la DB, attend HighErrorRate firing **sans raccourcir les 5 min**,
puis redémarre la DB et attend le retour sous 5 %. Il sauvegarde également p95,
débit et heap. La résolution peut prendre le temps de la fenêtre de 5 min.

Une navigation anonyme vers `/produits` produit une redirection vers `/login`,
pas une requête DB. C'est pourquoi ce scénario utilise une vraie session et
vérifie l'accès à `/produits` avant de simuler la panne.

Pour la latence et le trafic, observer les valeurs sous charge : HighLatencyP95
ne se déclenche que si p95 dépasse 500 ms pendant 5 min ; HighRequestRate demande
plus de 100 req/s pendant 5 min. Si ces valeurs ne sont pas atteintes, documenter
les mesures réelles. Les tests synthétiques couvrent ces seuils séparément.

## Validation des règles (SC-03.10)

```powershell
powershell -File scripts/check-prometheus.ps1
```

Le script utilise `/bin/promtool` comme entrypoint de l'image officielle 2.55.1 :
configuration valide, **SUCCESS: 5 rules found**, puis tests unitaires. Les neuf
groupes de scénarios couvrent déclenchement, durées, résolution et valeurs aux
seuils exacts. Les requêtes de taux nécessitent aussi le remplissage de leur fenêtre.

## Rechargement et persistance (SC-03.11)

```powershell
curl.exe -X POST http://localhost:9090/-/reload
docker compose -f devops/monitoring/compose.yaml restart prometheus
```

Attendre `/-/ready`, vérifier les cibles puis réexécuter une requête historique
avec son horodatage antérieur au redémarrage. La vérification automatique sauvegarde les réponses avant et après :

```powershell
python scripts/check-prometheus-persistence.py --project <projet-monitoring> `
  --compose-file devops/monitoring/compose.yaml --output docs/sprint3/S3-03/preuves
```

Ne pas utiliser `down -v` : cela
supprimerait le volume et les preuves de persistance.

## Preuves et bilan

[Résultats et écarts documentés](VALIDATION.md).
Les preuves brutes sont déposées dans `docs/sprint3/S3-03/preuves/` (ignoré par Git
selon la convention du dépôt) et livrées séparément dans le dossier outputs de la
session. Le bilan décrit SC-03.1 à SC-03.11 et distingue les observations réelles
des tests synthétiques.

Sur ce poste, Apache occupe 8080. La configuration versionnée garde la cible
8080 du document ; la recette isolée utilise un override local non versionné
vers `host.docker.internal:8098`. Aucun arrêt d'Apache n'est nécessaire.
