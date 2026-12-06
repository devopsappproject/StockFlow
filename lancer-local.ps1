<#
.SYNOPSIS
    Lance StockFlow en local : la base dans Docker, l'application en Maven.

.DESCRIPTION
    application.properties ne fixe aucune valeur par defaut pour la base :
    l'URL vient de SPRING_DATASOURCE_URL. C'est voulu, la configuration est
    fournie par l'exterieur (compose en local, secrets GitHub en recette).
    Consequence : "mvn spring-boot:run" lance seul echoue toujours sur
    "Failed to determine suitable jdbc url".

    Ce script lit .env, demarre la base si besoin, attend qu'elle reponde,
    puis lance l'application avec les bonnes variables. Les variables ne
    vivent que le temps de l'execution : rien n'est laisse dans le terminal.

.PARAMETER Tests
    Lance la suite de tests au lieu de l'application.

.PARAMETER BaseSeulement
    Demarre uniquement la base et s'arrete la.

.EXAMPLE
    .\lancer-local.ps1
    .\lancer-local.ps1 -Tests
    .\lancer-local.ps1 -BaseSeulement
#>
[CmdletBinding()]
param(
    [switch] $Tests,
    [switch] $BaseSeulement
)

$ErrorActionPreference = 'Stop'
Set-Location -Path $PSScriptRoot

# ---------- 1. Lecture du .env ----------

$fichierEnv = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path $fichierEnv)) {
    Write-Error "Fichier .env introuvable. Copiez .env.example en .env et renseignez vos valeurs."
}

$valeurs = @{}
foreach ($ligne in Get-Content $fichierEnv) {
    if ($ligne -match '^\s*#' -or $ligne -notmatch '=') { continue }
    $cle, $valeur = $ligne -split '=', 2
    $valeurs[$cle.Trim()] = $valeur.Trim().Trim('"').Trim("'")
}

function Valeur($cle, $defaut) {
    if ($valeurs.ContainsKey($cle) -and $valeurs[$cle]) { return $valeurs[$cle] }
    return $defaut
}

$baseNom  = Valeur 'POSTGRES_DB'       'stockflow'
$baseUser = Valeur 'POSTGRES_USER'     'stockflow'
$basePass = Valeur 'POSTGRES_PASSWORD' 'stockflow'
$basePort = Valeur 'POSTGRES_PORT'     '5433'

# ---------- 2. Demarrage de la base ----------

$etat = (docker inspect -f '{{.State.Status}}' stockflow-db 2>$null)
if ($LASTEXITCODE -ne 0 -or $etat -ne 'running') {
    Write-Host "Demarrage de la base PostgreSQL..." -ForegroundColor Cyan
    docker compose up -d db | Out-Null
    if ($LASTEXITCODE -ne 0) { Write-Error "Impossible de demarrer le conteneur de base." }
} else {
    Write-Host "Base PostgreSQL deja demarree." -ForegroundColor DarkGray
}

# Le conteneur repond "running" avant que PostgreSQL n'accepte les connexions :
# on attend le healthcheck plutot que de lancer l'application trop tot.
Write-Host "Attente de la base..." -NoNewline
$prete = $false
for ($i = 0; $i -lt 40; $i++) {
    $sante = (docker inspect -f '{{.State.Health.Status}}' stockflow-db 2>$null)
    if ($sante -eq 'healthy') { $prete = $true; break }
    Write-Host '.' -NoNewline
    Start-Sleep -Milliseconds 1000
}
Write-Host ''
if (-not $prete) { Write-Error "La base n'est pas devenue disponible. Voir : docker compose logs db" }
Write-Host "Base prete sur le port $basePort." -ForegroundColor Green

if ($BaseSeulement) { return }

# ---------- 3. Variables attendues par Spring ----------

# localhost:<port publie> depuis la machine hote. A l'interieur du reseau
# Docker, compose utilise db:5432 : les deux ne sont pas interchangeables.
$env:SPRING_DATASOURCE_URL      = "jdbc:postgresql://localhost:$basePort/$baseNom"
$env:SPRING_DATASOURCE_USERNAME = $baseUser
$env:SPRING_DATASOURCE_PASSWORD = $basePass
$env:STOCKFLOW_ADMIN_EMAIL      = Valeur 'STOCKFLOW_ADMIN_EMAIL'    'admin'
$env:STOCKFLOW_ADMIN_PASSWORD   = Valeur 'STOCKFLOW_ADMIN_PASSWORD' 'admin'

Write-Host "URL JDBC : $env:SPRING_DATASOURCE_URL" -ForegroundColor DarkGray

# ---------- 4. Lancement ----------

if ($Tests) {
    Write-Host "Lancement de la suite de tests..." -ForegroundColor Cyan
    mvn -B -ntp test
    exit $LASTEXITCODE
}

$occupe = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($occupe) {
    $pid8080 = ($occupe | Select-Object -First 1).OwningProcess
    Write-Error "Le port 8080 est deja utilise par le processus $pid8080. Arretez-le (Stop-Process -Id $pid8080) ou, s'il s'agit du conteneur, docker compose stop app."
}

Write-Host "Lancement de l'application sur http://localhost:8080 (Ctrl+C pour arreter)." -ForegroundColor Cyan
mvn -B -ntp spring-boot:run
