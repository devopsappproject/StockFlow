[CmdletBinding()]
param()
$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$PrometheusRoot = (Resolve-Path (Join-Path $Root "devops/monitoring/prometheus")).Path
$Image = "prom/prometheus:v3.7.3"

function Invoke-Promtool {
    param([string[]]$Arguments)
    & docker run --rm --entrypoint /bin/promtool --mount "type=bind,source=$PrometheusRoot,target=/etc/prometheus,readonly" --workdir /etc/prometheus/tests $Image @Arguments
    if ($LASTEXITCODE -ne 0) { throw "promtool a échoué : $Arguments" }
}

Invoke-Promtool -Arguments @("check", "config", "--syntax-only", "/etc/prometheus/prometheus.yml")
Invoke-Promtool -Arguments @("check", "config", "/etc/prometheus/prometheus-compose.yml")
Invoke-Promtool -Arguments @("check", "rules", "/etc/prometheus/rules/stockflow.yml")
Invoke-Promtool -Arguments @("test", "rules", "stockflow.test.yml")
if (Get-Command kubectl -ErrorAction SilentlyContinue) {
    & kubectl kustomize (Join-Path $Root "devops/monitoring/prometheus") | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Le rendu Kustomize a échoué." }
    Write-Host "Rendu Kustomize valide (aucune application au cluster)."
}
Write-Host "Vérification Prometheus réussie."
