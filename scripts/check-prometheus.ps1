[CmdletBinding()]
param()
$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$PrometheusRoot = (Resolve-Path (Join-Path $Root "devops/monitoring/prometheus")).Path
$Image = "prom/prometheus:v2.55.1"

function Invoke-Promtool {
    param([string[]]$Arguments)
    & docker run --rm --entrypoint /bin/promtool --mount "type=bind,source=$PrometheusRoot,target=/etc/prometheus,readonly" --workdir /etc/prometheus/tests $Image @Arguments
    if ($LASTEXITCODE -ne 0) { throw "promtool a échoué : $Arguments" }
}
Invoke-Promtool -Arguments @("check", "config", "/etc/prometheus/prometheus.yml")
Invoke-Promtool -Arguments @("check", "rules", "/etc/prometheus/rules/stockflow-alerts.yml")
Invoke-Promtool -Arguments @("test", "rules", "stockflow.test.yml")
Write-Host "Vérification Prometheus réussie."
