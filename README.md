# StockFlow

Application de gestion des stocks, des fournisseurs et des commandes.
Projet final DevOps - equipe StockFlow.

**Sprint 1 : Authentification** (US-01 a US-05 du backlog).

---

## 1. Architecture

Architecture MVC en couches, conforme au cahier des charges.

```
Navigateur
    |
    v
 Controller   (ma.isga.stockflow.controller)  -> routes HTTP, validation des formulaires
    |
    v
 Service      (ma.isga.stockflow.service)     -> regles metier, transactions
    |
    v
 Repository   (ma.isga.stockflow.repository)  -> acces aux donnees (Spring Data JPA)
    |
    v
 PostgreSQL
```

La vue est rendue cote serveur avec Thymeleaf (`src/main/resources/templates`).

| Besoin | Technologie |
|---|---|
| Langage | Java 21 |
| Framework | Spring Boot 3.5 (Spring MVC) |
| Persistance | Spring Data JPA / Hibernate |
| Base de donnees | PostgreSQL 16 |
| Securite | Spring Security 6 (BCrypt) |
| Vues | Thymeleaf |
| Tests | JUnit 5, Spring Security Test, H2 |
| Build | Apache Maven |
| Conteneurisation | Docker + Docker Compose |

### Arborescence

```
StockFlow/
├── Dockerfile              build multi-stage (compilation / execution separees)
├── compose.yaml            application + PostgreSQL + volume persistant
├── .env.example            modele de configuration (le .env n'est jamais versionne)
├── pom.xml
├── kubernetes/             manifestes Kubernetes (namespace, PostgreSQL, application, service, HPA)
├── scripts/                tests de charge (PowerShell et Bash)
├── assets/                 backlog Jira, diagramme de classes, cas d'utilisation
└── src/
    ├── main/
    │   ├── java/ma/isga/stockflow/
    │   │   ├── config/         securite, filtres, compte admin initial
    │   │   ├── controller/     couche presentation
    │   │   ├── dto/            formulaires et validation
    │   │   ├── model/          entites JPA
    │   │   ├── repository/     acces aux donnees
    │   │   └── service/        regles metier
    │   └── resources/
    │       ├── static/css/     systeme de design
    │       └── templates/      vues Thymeleaf
    └── test/java/ma/isga/stockflow/   tests unitaires et d'integration
```

---

## 2. Demarrage rapide

### Avec Docker Compose (recommande)

```bash
cp .env.example .env
docker compose up --build
```

L'application est disponible sur http://localhost:8080

### En local (base dans Docker, application dans l'IDE)

```bash
docker compose up -d db
mvn spring-boot:run
```

### Lancer les tests

```bash
mvn test
```

Les tests utilisent une base H2 en memoire : aucun service externe n'est requis.

### Kubernetes (Minikube)

Prerequis : Docker Desktop demarre, `minikube` et `kubectl` dans le PATH.
Minikube utilise le driver Docker : le noeud Kubernetes tourne dans un conteneur Docker.

> Le HPA demarre a **1 replica** et monte jusqu'a **3 maximum** pour menager un
> poste de developpement. Minikube peut tourner avec **2 CPU et 3 Go**. En dessous
> de 2 CPU / 3 Go, les JVM et PostgreSQL saturent et les probes peuvent echouer
> pendant le demarrage.

#### 1. Demarrer le cluster

```powershell
minikube start --driver=docker --container-runtime=containerd --cpus=2 --memory=3072
minikube addons enable metrics-server
kubectl get nodes
kubectl top nodes
```

Si un cluster existe deja avec d'autres ressources, minikube ne permet pas de les
modifier : il faut le recreer.

```powershell
minikube delete
minikube start --driver=docker --container-runtime=containerd --cpus=2 --memory=3072
```

#### 2. Construire l'image dans minikube

L'image doit etre construite dans le daemon de minikube pour que le cluster puisse
la trouver sans registre externe (`imagePullPolicy: IfNotPresent`).

```powershell
minikube image build -t stockflow:1.0.0 .
minikube image ls | Select-String stockflow
```

#### 3. Deployer l'application

```powershell
kubectl apply -k kubernetes/
kubectl -n stockflow rollout status deploy/stockflow-postgres --timeout=180s
kubectl -n stockflow rollout status deploy/stockflow --timeout=420s
kubectl -n stockflow get pods,svc,hpa -o wide
kubectl -n stockflow top pods
kubectl -n stockflow get hpa stockflow
```

Le HPA peut afficher `cpu: <unknown>` pendant deux a quatre minutes, le temps que
metrics-server collecte les premieres metriques. Il doit ensuite afficher une
valeur du type `cpu: 40%/60%`.

Configuration utilisee par le HPA :

- request CPU : `500m`, limite CPU : `1000m`
- cible : `60 %` de la request, soit environ `300m` par pod
- replicas : `1` minimum, `3` maximum
- au repos, l'application reste normalement a 1 replica

Les probes utilisent un timeout de 5 s et un startup probe de 300 s pour laisser
le temps aux JVM de demarrer. Le readiness ne depend pas du health DB pour eviter
les faux negatifs pendant les pics de charge.

#### 4. Acceder a l'application

```powershell
kubectl -n stockflow port-forward svc/stockflow 8080:80
```

Ouvrir http://localhost:8080 et se connecter avec `admin` / `admin`, puis changer
le mot de passe. Verification de la sante :

```powershell
curl.exe -s http://localhost:8080/actuator/health
```

La reponse attendue contient `{"status":"UP",...}`.

#### 5. Visualiser le scaling dans le dashboard

Le dashboard Kubernetes de minikube permet de suivre les pods, les replicas et
le CPU/RAM en direct via metrics-server.

```powershell
minikube addons enable dashboard
minikube dashboard
```

Si le navigateur ne s'ouvre pas, utiliser un port-forward :

```powershell
kubectl -n kubernetes-dashboard port-forward svc/kubernetes-dashboard 9090:80
```

Ouvrir http://localhost:9090 puis cliquer sur `Skip`.

Dans le dashboard :

- choisir le namespace `stockflow`
- `Workloads > Deployments > stockflow` : replicas et etat des pods
- `Workloads > Horizontal Pod Autoscalers` : cible CPU et replicas actuels
- `Pods` : CPU et memoire par pod

Le dashboard affiche l'etat instantane, pas l'historique. Pour des graphes
temporels CPU/HPA, utiliser Prometheus + Grafana.

#### 6. Tester le HPA

Le HPA fait varier l'application de 1 a 3 replicas selon le CPU (cible 60 %).
Utiliser trois terminaux :

```powershell
# Terminal 1 : observer le HPA
kubectl -n stockflow get hpa stockflow -w
```

```powershell
# Terminal 2 : exposer le service en local
kubectl -n stockflow port-forward svc/stockflow 8080:80
```

```powershell
# Terminal 3 : lancer la charge
powershell -ExecutionPolicy Bypass -File scripts/load-test.ps1 -DurationSeconds 300 -Concurrency 20
```

Sous Linux/macOS :

```bash
./scripts/load-test.sh http://localhost:8080 300 20
```

Le script envoie des requetes sur `/`, `/produits` et `/login`. Garder le dashboard
ouvert pendant le test permet de voir les replicas et le CPU evoluer en direct.
La montee en charge est aussi visible avec `kubectl -n stockflow get hpa -w` et
`kubectl -n stockflow top pods`.

Resultat attendu avec 20 clients : le HPA monte progressivement (par exemple
`1 -> 2 -> 3`), les pods restent `Ready`, puis le HPA redescend vers 1 apres la
charge (stabilisation de 60 s). Verification :

```powershell
kubectl -n stockflow get hpa stockflow
kubectl -n stockflow get pods
```

#### 7. Rebuild apres modification du code

```powershell
minikube image build -t stockflow:1.0.0 .
kubectl apply -k kubernetes/
kubectl -n stockflow rollout restart deploy/stockflow
kubectl -n stockflow rollout status deploy/stockflow --timeout=420s
kubectl -n stockflow get pods
```

#### 8. Nettoyage

```powershell
kubectl delete -k kubernetes/
minikube delete
```

Remarque : `kubernetes/13-servicemonitor.yaml` n'est pas inclus dans
`kustomization.yaml` car il necessite Prometheus Operator (`ServiceMonitor`).

---

## 3. Premiere connexion

Au premier demarrage, un compte administrateur est cree automatiquement :

| Identifiant | Mot de passe |
|---|---|
| `admin` | `admin` |

**Le changement de mot de passe est obligatoire des la premiere connexion.**
Tant qu'il n'est pas fait, aucune autre page de l'application n'est accessible :
la redirection est appliquee par un filtre serveur, pas seulement apres le login.

Les identifiants du compte initial sont configurables sans toucher au code :

```bash
STOCKFLOW_ADMIN_EMAIL=admin@stockflow.ma
STOCKFLOW_ADMIN_PASSWORD=UnMotDePasseSolide1
```

Si un compte portant cet identifiant existe deja, rien n'est recree.

---

## 4. Perimetre livre (sprint 1)

| US | Fonctionnalite | Ou |
|---|---|---|
| US-01 | Gerer les comptes utilisateurs et les roles | `/utilisateurs` |
| US-02 | S'authentifier avec email et mot de passe | `/login` |
| US-03 | Se deconnecter et expirer la session | menu utilisateur |
| US-04 | Reinitialiser son mot de passe | `/changer-mot-de-passe` |
| US-05 | Restreindre l'acces selon le role | `/acces-refuse` |

### US-01 - Comptes et roles

- Creation d'un compte avec nom, email et role (Administrateur ou Gestionnaire).
- Email unique, verifie sans tenir compte de la casse.
- Activation / desactivation : un compte desactive ne peut plus se connecter.
- Fonctionnalite reservee aux administrateurs.

### US-02 - Authentification

- Connexion par email et mot de passe.
- Mots de passe stockes haches en BCrypt, jamais en clair.
- Message d'erreur volontairement generique : il ne precise jamais si c'est
  l'email ou le mot de passe qui est faux.
- Apres **5 echecs consecutifs**, le compte est verrouille **15 minutes**.
  Un administrateur peut le deverrouiller immediatement depuis la liste.

### US-03 - Deconnexion et session

- Bouton de deconnexion dans le menu utilisateur, present sur toutes les pages.
- Session expiree apres **30 minutes d'inactivite**
  (`server.servlet.session.timeout=30m`).
- Apres expiration, toute page protegee redirige vers `/login?expiree`
  avec un message explicite.

### US-04 - Reinitialisation du mot de passe

Variante retenue pour le sprint 1 : **reinitialisation par un administrateur**
(pas d'envoi d'email, qui demanderait un serveur SMTP).

1. L'administrateur definit un mot de passe provisoire depuis `/utilisateurs`.
2. Le compte est marque "mot de passe provisoire".
3. A sa prochaine connexion, l'utilisateur est force de le changer.

La politique de securite est centralisee dans `PolitiqueMotDePasse` :
8 caracteres minimum, une majuscule, une minuscule et un chiffre.

### US-05 - Restriction par role

- Un gestionnaire ne peut pas gerer les utilisateurs.
- Un acces non autorise renvoie **403** avec un message explicite.
- Le controle est fait cote serveur, a deux niveaux :
  regle d'URL dans `SecurityConfig` **et** `@PreAuthorize` sur le controleur.
  Masquer le lien dans le menu n'est qu'un confort d'affichage.

---

## 5. Tests

```bash
mvn test
```

| Classe | Couverture |
|---|---|
| `UtilisateurServiceTest` | regles metier : unicite, hachage, verrouillage, politique de mot de passe |
| `SecuriteWebTest` | protection des URL, roles, 403, changement impose |

---

## 6. Configuration

Toutes les valeurs sensibles passent par des variables d'environnement.
Aucun mot de passe n'est ecrit dans le code, le `Dockerfile` ou le depot Git.

| Variable | Defaut | Role |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/stockflow` | URL JDBC |
| `SPRING_DATASOURCE_USERNAME` | `stockflow` | utilisateur de la base |
| `SPRING_DATASOURCE_PASSWORD` | `stockflow` | mot de passe de la base |
| `STOCKFLOW_ADMIN_EMAIL` | `admin` | identifiant du compte initial |
| `STOCKFLOW_ADMIN_PASSWORD` | `admin` | mot de passe provisoire initial |
| `PROMETHEUS_PORT` | `9090` | port publie de Prometheus |
| `GRAFANA_PORT` | `3000` | port publie de Grafana |
| `GRAFANA_USER` | `admin` | identifiant Grafana |
| `GRAFANA_PASSWORD` | `admin` | mot de passe Grafana |

---

## 7. Supervision locale : Prometheus et Grafana

L'application expose ses metriques sur `/actuator/prometheus` (Actuator +
Micrometer, mis en place en S3-00). Prometheus les collecte, Grafana les
affiche.

### Demarrer la pile

```powershell
docker compose --profile monitoring up -d
```

| Service | URL | Identifiants |
|---|---|---|
| Application | http://localhost:8080 | `admin` / voir `.env` |
| Prometheus | http://localhost:9090 | aucun |
| Grafana | http://localhost:3000 | `admin` / `admin` |

Prometheus et Grafana sont dans le **profil `monitoring`** : un
`docker compose up -d` ordinaire ne les demarre pas. Personne n'est oblige
de faire tourner la supervision pour developper.

La cible de collecte est `host.docker.internal:8080`, et non le nom de
service `app`. Elle reste donc valable que l'application tourne en
conteneur ou directement en Maven sur la machine : une seule configuration
pour les deux facons de travailler.

### Tout est provisionne par fichier

Au premier demarrage, Grafana cree seul sa source de donnees, son tableau
de bord et ses regles d'alerte. Aucun clic n'est necessaire, et tout est
versionne :

```
devops/monitoring/
  prometheus/prometheus.yml                        collecte
  grafana/provisioning/datasources/prometheus.yml  source de donnees
  grafana/provisioning/dashboards/stockflow.yml    chargeur de tableaux
  grafana/provisioning/alerting/stockflow-alertes.yml  regles d'alerte
  grafana/dashboards/stockflow-application.json    le tableau de bord
```

Le tableau de bord est verrouille en lecture dans l'interface
(`allowUiUpdates: false`). Une retouche a la main serait ecrasee au
redemarrage : la source est le fichier JSON, pas l'interface.

### Le tableau de bord

Disponibilite, temps de fonctionnement, debit, taux d'erreurs 5xx et
latence p95 en bandeau ; puis le trafic par code de reponse, les
percentiles de latence, la memoire JVM, le processeur, le pool de
connexions HikariCP et les points d'entree les plus sollicites.

Les percentiles s'appuient sur les histogrammes actives en S3-00. Une
moyenne basse peut cacher une minorite de requetes tres lentes, et c'est
celle-la que l'utilisateur remarque : d'ou p50, p95 et p99 plutot qu'une
moyenne.

### Les alertes

| Alerte | Seuil | Delai |
|---|---|---|
| Application injoignable | `up < 1` | 2 min |
| Taux d'erreurs serveur anormal | > 5 % de 5xx | 5 min |
| Latence p95 degradee | > 2 s | 5 min |
| Memoire JVM proche de la limite | > 90 % du tas | 10 min |

Les etats se consultent dans Grafana, menu **Alerting > Alert rules**.

Pour verifier que l'alerting fonctionne, arreter l'application et observer
`Application injoignable` passer de `inactive` a `pending` puis `firing`
(compter environ trois minutes), puis se resoudre au redemarrage.

### Reporter les tableaux de bord dans Kubernetes

Les memes fichiers JSON sont reutilisables tels quels avec
kube-prometheus-stack : il suffit de les publier en ConfigMap portant le
label `grafana_dashboard: "1"`, que le sidecar de Grafana ramasse
automatiquement.

```powershell
kubectl -n monitoring create configmap stockflow-dashboards `
  --from-file=devops/monitoring/grafana/dashboards/ `
  --dry-run=client -o yaml | kubectl apply -f -
kubectl -n monitoring label configmap stockflow-dashboards grafana_dashboard=1 --overwrite
```

La collecte, elle, passe alors par `kubernetes/13-servicemonitor.yaml`
plutot que par `prometheus.yml`.

### Arreter

```powershell
docker compose --profile monitoring stop
```

Ne pas utiliser `docker compose down -v` : le `-v` supprime les volumes,
donc les donnees de l'application **et** l'historique de Prometheus.

---

## 8. Suite du projet

- **Sprint 2** : produits, fournisseurs, mouvements de stock (US-06 a US-17).
- **Sprint 3** : commandes, alertes, tableau de bord metier (US-18 a US-29).
- **TECH-01** : remplacer `spring.jpa.hibernate.ddl-auto=update` par des
  migrations versionnees (Flyway ou Liquibase) avant la mise en production.
- **TECH-05** : pipeline CI/CD et manifestes Kubernetes.

## Supervision Prometheus (SAD-62)

Configuration partagée avec Grafana, requêtes PromQL, cinq alertes et recette :
[guide Prometheus](devops/monitoring/prometheus/README.md).

```powershell
# StockFlow doit déjà être démarrée sur localhost:8080.
docker compose -f devops/monitoring/compose.yaml up -d prometheus
# Prometheus : http://localhost:9090
powershell -File scripts/check-prometheus.ps1
```
