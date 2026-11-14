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

---

## 7. Suite du projet

- **Sprint 2** : produits, fournisseurs, mouvements de stock (US-06 a US-17).
- **Sprint 3** : commandes, alertes, tableau de bord metier (US-18 a US-29).
- **TECH-01** : remplacer `spring.jpa.hibernate.ddl-auto=update` par des
  migrations versionnees (Flyway ou Liquibase) avant la mise en production.
- **TECH-05** : pipeline CI/CD et manifestes Kubernetes.
