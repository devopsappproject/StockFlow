[CmdletBinding()]
param(
  [switch]$Recreate,
  [switch]$Build,
  [switch]$SkipLoadTest,
  [switch]$SkipDashboard,
  [switch]$OpenDashboard,
  [string]$ImageTar = "",
  [int]$Cpus = 2,
  [int]$MemoryMB = 3072,
  [int]$DurationSeconds = 120,
  [int]$Concurrency = 20,
  [int]$ScaleUpTimeoutSeconds = 300,
  [int]$ScaleDownTimeoutSeconds = 240
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
$LogDir = Join-Path $Root "target\minikube-test"
New-Item -ItemType Directory -Path $LogDir -Force | Out-Null

$script:LoadOut = $null
$script:LoadErr = $null

function Write-Step {
  param([string]$Message)
  Write-Host "`n=== $Message ===" -ForegroundColor Cyan
}

function Write-Info {
  param([string]$Message)
  Write-Host "[INFO] $Message" -ForegroundColor Yellow
}

function Write-Ok {
  param([string]$Message)
  Write-Host "[OK] $Message" -ForegroundColor Green
}

function Resolve-Exe {
  param(
    [string]$Name,
    [string[]]$Candidates
  )

  $command = Get-Command $Name -ErrorAction SilentlyContinue
  if ($command) {
    return $command.Source
  }

  foreach ($candidate in $Candidates) {
    if (Test-Path -LiteralPath $candidate) {
      return $candidate
    }
  }

  throw "$Name introuvable. Installe-le ou ajoute-le au PATH."
}

function Invoke-Native {
  param(
    [string]$File,
    [string[]]$Arguments
  )

  Write-Host "> $([System.IO.Path]::GetFileName($File)) $($Arguments -join ' ')" -ForegroundColor DarkGray
  & $File @Arguments

  if ($LASTEXITCODE -ne 0) {
    throw "Commande en echec: $File $($Arguments -join ' ')"
  }
}

function Stop-PortProcess {
  param([int]$Port)

  $connections = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
  if (-not $connections) {
    return
  }

  foreach ($processId in ($connections.OwningProcess | Sort-Object -Unique)) {
    if ($processId -and $processId -ne $PID) {
      Stop-Process -Id $processId -Force -ErrorAction SilentlyContinue
    }
  }

  Start-Sleep -Milliseconds 500
}

function Start-PortForward {
  param(
    [string]$Namespace,
    [string]$Service,
    [int]$LocalPort,
    [int]$RemotePort,
    [string]$Name
  )

  Stop-PortProcess -Port $LocalPort

  $outputLog = Join-Path $LogDir "$Name-portforward.log"
  $errorLog = Join-Path $LogDir "$Name-portforward.err.log"
  $arguments = @("-n", $Namespace, "port-forward", "svc/$Service", "${LocalPort}:${RemotePort}")

  $process = Start-Process -FilePath $Kubectl -ArgumentList $arguments -PassThru -WindowStyle Hidden -RedirectStandardOutput $outputLog -RedirectStandardError $errorLog
  $deadline = (Get-Date).AddSeconds(30)

  while ((Get-Date) -lt $deadline) {
    if (Get-NetTCPConnection -LocalPort $LocalPort -State Listen -ErrorAction SilentlyContinue) {
      Write-Ok "Port-forward $Name sur $LocalPort (PID $($process.Id))"
      return $process
    }

    $process.Refresh()
    if ($process.HasExited) {
      break
    }

    Start-Sleep -Milliseconds 500
  }

  $details = Get-Content -LiteralPath $errorLog -Raw -ErrorAction SilentlyContinue
  throw "Port-forward $Name impossible sur le port $LocalPort. $details"
}

function Wait-Http {
  param(
    [string]$Url,
    [int]$TimeoutSeconds = 120
  )

  $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
  $lastError = "aucune reponse"

  while ((Get-Date) -lt $deadline) {
    try {
      $response = Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 5
      if ([int]$response.StatusCode -eq 200) {
        return $response
      }

      $lastError = "HTTP $($response.StatusCode)"
    } catch {
      $lastError = $_.Exception.Message
    }

    Start-Sleep -Seconds 2
  }

  throw "URL indisponible: $Url ($lastError)"
}

function Get-KubectlJson {
  param([string[]]$Arguments)

  $raw = & $Kubectl @Arguments 2>$null
  if ($LASTEXITCODE -ne 0) {
    throw "kubectl $($Arguments -join ' ') a echoue."
  }

  $json = ($raw -join "`n")
  return ($json | ConvertFrom-Json)
}

function Get-AppPodState {
  $data = Get-KubectlJson -Arguments @("-n", "stockflow", "get", "pods", "-l", "app=stockflow", "-o", "json")
  $ready = 0
  $total = 0
  $restarts = 0

  foreach ($pod in $data.items) {
    $total++

    if ($pod.status.containerStatuses -and $pod.status.containerStatuses[0].ready) {
      $ready++
    }

    if ($pod.status.containerStatuses) {
      $restarts += [int]$pod.status.containerStatuses[0].restartCount
    }
  }

  return [pscustomobject]@{
    Ready = $ready
    Total = $total
    Restarts = $restarts
  }
}

function Get-HpaState {
  $data = Get-KubectlJson -Arguments @("-n", "stockflow", "get", "hpa", "stockflow", "-o", "json")
  $metrics = @($data.status.currentMetrics)
  $cpu = $null

  if ($metrics.Count -gt 0 -and $metrics[0].resource) {
    $cpu = $metrics[0].resource.current.averageUtilization
  }

  return [pscustomobject]@{
    Current = [int]$data.status.currentReplicas
    Desired = [int]$data.status.desiredReplicas
    Cpu = $cpu
  }
}

function Wait-AppReady {
  param(
    [int]$Minimum,
    [int]$TimeoutSeconds = 180
  )

  $deadline = (Get-Date).AddSeconds($TimeoutSeconds)

  while ((Get-Date) -lt $deadline) {
    $state = Get-AppPodState
    if ($state.Total -ge $Minimum -and $state.Ready -eq $state.Total) {
      return $state
    }

    Start-Sleep -Seconds 3
  }

  $state = Get-AppPodState
  throw "Pods StockFlow non prets: $($state.Ready)/$($state.Total)."
}

function Wait-HpaBaseline {
  param(
    [int]$Expected = 1,
    [int]$TimeoutSeconds = 300
  )

  $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
  $lastState = $null

  while ((Get-Date) -lt $deadline) {
    $hpa = Get-HpaState
    $lastState = $hpa

    if ($hpa.Current -eq $Expected -and $hpa.Desired -eq $Expected -and $null -ne $hpa.Cpu) {
      return $hpa
    }

    Start-Sleep -Seconds 5
  }

  throw "HPA non stabilise a $Expected replicas (current=$($lastState.Current), desired=$($lastState.Desired), cpu=$($lastState.Cpu))."
}

function Find-ImageTar {
  param([string]$ExplicitPath)

  if ($ExplicitPath) {
    if (-not (Test-Path -LiteralPath $ExplicitPath)) {
      throw "ImageTar introuvable: $ExplicitPath"
    }

    return (Resolve-Path -LiteralPath $ExplicitPath).Path
  }

  $candidates = @(
    (Join-Path $Root "target\stockflow-1.0.0.tar"),
    (Join-Path $env:TEMP "opencode\stockflow-1.0.0.tar")
  )

  foreach ($candidate in $candidates) {
    if (Test-Path -LiteralPath $candidate) {
      return (Resolve-Path -LiteralPath $candidate).Path
    }
  }

  return $null
}

function Test-MinikubeImage {
  $images = (& $Minikube image ls 2>$null) -join "`n"
  return ($images -match "stockflow:1\.0\.0")
}

function Show-Diagnostics {
  Write-Host "`n--- Diagnostics ---" -ForegroundColor Red

  try {
    & $Kubectl -n stockflow get pods -o wide
  } catch {
  }

  try {
    & $Kubectl -n stockflow get hpa
  } catch {
  }

  try {
    & $Kubectl -n stockflow top pods
  } catch {
  }

  try {
    & $Kubectl -n stockflow get events --sort-by=.lastTimestamp | Select-Object -Last 20
  } catch {
  }

  if ($script:LoadErr -and (Test-Path -LiteralPath $script:LoadErr)) {
    Write-Host "--- Load test stderr ---" -ForegroundColor Red
    Get-Content -LiteralPath $script:LoadErr -Tail 30
  }
}

try {
  Write-Step "Resolution des outils"
  $Minikube = Resolve-Exe -Name "minikube" -Candidates @("C:\Program Files\Kubernetes\Minikube\minikube.exe")
  $Kubectl = Resolve-Exe -Name "kubectl" -Candidates @("C:\Program Files\Docker\Docker\resources\bin\kubectl.exe")
  $Docker = Resolve-Exe -Name "docker" -Candidates @("C:\Program Files\Docker\Docker\resources\bin\docker.exe")
  Write-Ok "minikube: $Minikube"
  Write-Ok "kubectl: $Kubectl"

  Write-Step "Verification de Docker"
  & $Docker info *> $null
  if ($LASTEXITCODE -ne 0) {
    throw "Docker Desktop n'est pas demarre."
  }
  Write-Ok "Docker est demarre"

  Write-Step "Preparation du cluster minikube"
  if ($Recreate) {
    Write-Info "Suppression du profil minikube existant"
    $previousErrorAction = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $Minikube delete 2>$null | Out-Null
    $ErrorActionPreference = $previousErrorAction
    Write-Info "Suppression terminee ou aucun profil a supprimer"
  }

  Invoke-Native -File $Minikube -Arguments @(
    "start",
    "--driver=docker",
    "--container-runtime=containerd",
    "--cpus=$Cpus",
    "--memory=$MemoryMB"
  )
  Write-Ok "Cluster minikube demarre ($Cpus CPU / $MemoryMB Mo)"

  Write-Step "Activation des addons"
  Invoke-Native -File $Minikube -Arguments @("addons", "enable", "metrics-server")
  Write-Ok "metrics-server active"

  if (-not $SkipDashboard) {
    Invoke-Native -File $Minikube -Arguments @("addons", "enable", "dashboard")
    Write-Ok "dashboard active"
  }

  Write-Step "Preparation de l'image StockFlow"
  if ($Build) {
    Invoke-Native -File $Minikube -Arguments @("image", "build", "-t", "stockflow:1.0.0", $Root)
    Write-Ok "Image construite dans minikube"
  } elseif (Test-MinikubeImage) {
    Write-Ok "Image stockflow:1.0.0 deja presente dans minikube"
  } else {
    $tarPath = Find-ImageTar -ExplicitPath $ImageTar
    if ($tarPath) {
      Invoke-Native -File $Minikube -Arguments @("image", "load", $tarPath)
      Write-Ok "Image chargee depuis $tarPath"
    } else {
      Invoke-Native -File $Minikube -Arguments @("image", "build", "-t", "stockflow:1.0.0", $Root)
      Write-Ok "Image construite dans minikube"
    }
  }

  Write-Step "Deploiement des manifestes"
  Invoke-Native -File $Kubectl -Arguments @("apply", "-k", (Join-Path $Root "kubernetes"))
  Invoke-Native -File $Kubectl -Arguments @("-n", "stockflow", "rollout", "status", "deploy/stockflow-postgres", "--timeout=180s")
  Invoke-Native -File $Kubectl -Arguments @("-n", "stockflow", "rollout", "status", "deploy/stockflow", "--timeout=420s")
  Write-Ok "Deploiements prets"

  Write-Step "Verification des pods StockFlow"
  $podState = Wait-AppReady -Minimum 1 -TimeoutSeconds 180
  Write-Ok "Pods prets: $($podState.Ready)/$($podState.Total) (restarts=$($podState.Restarts))"

  Write-Step "Attente des metriques HPA"
  $baseline = Wait-HpaBaseline -Expected 1 -TimeoutSeconds 300
  Write-Ok "HPA stable: $($baseline.Current) replicas, CPU $($baseline.Cpu)%"

  Write-Step "Exposition de l'application"
  $appForward = Start-PortForward -Namespace "stockflow" -Service "stockflow" -LocalPort 8080 -RemotePort 80 -Name "app"
  Wait-Http -Url "http://localhost:8080/login" -TimeoutSeconds 120 | Out-Null
  Wait-Http -Url "http://localhost:8080/actuator/health" -TimeoutSeconds 60 | Out-Null
  $healthJson = Invoke-RestMethod -Uri "http://localhost:8080/actuator/health" -TimeoutSec 10
  if ($healthJson.status -ne "UP") {
    throw "Health StockFlow non UP: $($healthJson.status)"
  }
  Write-Ok "Application accessible sur http://localhost:8080 (health UP)"

  if (-not $SkipDashboard) {
    Write-Step "Exposition du dashboard"
    Invoke-Native -File $Kubectl -Arguments @("-n", "kubernetes-dashboard", "rollout", "status", "deploy/kubernetes-dashboard", "--timeout=180s")
    $dashboardForward = Start-PortForward -Namespace "kubernetes-dashboard" -Service "kubernetes-dashboard" -LocalPort 9090 -RemotePort 80 -Name "dashboard"
    Wait-Http -Url "http://localhost:9090" -TimeoutSeconds 60 | Out-Null
    Write-Ok "Dashboard accessible sur http://localhost:9090"

    if ($OpenDashboard) {
      Start-Process "http://localhost:9090" | Out-Null
    }
  }

  if (-not $SkipLoadTest) {
    Write-Step "Test de charge et scale-up"
    $loadScript = Join-Path $Root "scripts\load-test.ps1"
    $script:LoadOut = Join-Path $LogDir "load-test.log"
    $script:LoadErr = Join-Path $LogDir "load-test.err.log"
    $loadArguments = @(
      "-NoProfile",
      "-ExecutionPolicy", "Bypass",
      "-File", $loadScript,
      "-BaseUrl", "http://localhost:8080",
      "-DurationSeconds", "$DurationSeconds",
      "-Concurrency", "$Concurrency"
    )

    $loadProcess = Start-Process -FilePath "powershell.exe" -ArgumentList $loadArguments -PassThru -WindowStyle Hidden -RedirectStandardOutput $script:LoadOut -RedirectStandardError $script:LoadErr

    $maxReplicas = $baseline.Current
    $loadExitedAt = $null
    $scaleUpDeadline = (Get-Date).AddSeconds($ScaleUpTimeoutSeconds)

    while ((Get-Date) -lt $scaleUpDeadline) {
      $loadProcess.Refresh()
      $hpa = Get-HpaState

      if ($hpa.Current -gt $maxReplicas) {
        $maxReplicas = $hpa.Current
        Write-Info "Scale-up detecte: $maxReplicas replicas (desired=$($hpa.Desired), CPU=$($hpa.Cpu)%)"
      }

      if ($loadProcess.HasExited) {
        if (-not $loadExitedAt) {
          $loadExitedAt = Get-Date
        }

        if ($maxReplicas -gt $baseline.Current -and ((Get-Date) - $loadExitedAt).TotalSeconds -ge 15) {
          break
        }

        if ($maxReplicas -eq $baseline.Current -and ((Get-Date) - $loadExitedAt).TotalSeconds -ge 30) {
          break
        }
      }

      Start-Sleep -Seconds 5
    }

    if (-not $loadProcess.HasExited) {
      Write-Info "Arret du processus de charge apres $ScaleUpTimeoutSeconds s"
      if (-not $loadProcess.WaitForExit(30000)) {
        Stop-Process -Id $loadProcess.Id -Force -ErrorAction SilentlyContinue
      }
    }

    $loadOutput = Get-Content -LiteralPath $script:LoadOut -Raw -ErrorAction SilentlyContinue
    $requestCount = 0

    if ($loadOutput -match "Requetes envoyees:\s*(\d+)") {
      $requestCount = [int]$Matches[1]
    }

    if ($requestCount -le 0) {
      throw "Le test de charge n'a envoye aucune requete."
    }

    Write-Ok "Charge terminee: $requestCount requetes"

    if ($maxReplicas -le $baseline.Current) {
      throw "Scale-up non detecte: $($baseline.Current) replicas avant et $maxReplicas apres la charge."
    }

    $readyState = Wait-AppReady -Minimum $maxReplicas -TimeoutSeconds 180
    Write-Ok "Scale-up OK: $($baseline.Current) -> $maxReplicas replicas, pods prets: $($readyState.Ready)/$($readyState.Total)"

    Write-Step "Attente du scale-down"
    $scaleDownDeadline = (Get-Date).AddSeconds($ScaleDownTimeoutSeconds)
    $finalHpa = $null

    while ((Get-Date) -lt $scaleDownDeadline) {
      $hpa = Get-HpaState
      if ($hpa.Current -eq $baseline.Current -and $hpa.Desired -eq $baseline.Current) {
        $finalHpa = $hpa
        break
      }

      Write-Info "Scale-down en cours: current=$($hpa.Current), desired=$($hpa.Desired), CPU=$($hpa.Cpu)%"
      Start-Sleep -Seconds 10
    }

    if (-not $finalHpa) {
      throw "Scale-down non termine dans $ScaleDownTimeoutSeconds s."
    }

    $finalPods = Wait-AppReady -Minimum $baseline.Current -TimeoutSeconds 120
    Write-Ok "Scale-down OK: retour a $($finalHpa.Current) replicas, pods prets: $($finalPods.Ready)/$($finalPods.Total)"
  }

  Write-Step "Resume"
  Write-Ok "Cluster minikube operationnel"
  Write-Ok "Application: http://localhost:8080"
  if (-not $SkipDashboard) {
    Write-Ok "Dashboard: http://localhost:9090"
  }

  if (-not $SkipLoadTest) {
    Write-Ok "Charge: $requestCount requetes"
    Write-Ok "Replicas: $($baseline.Current) -> $maxReplicas -> $($finalHpa.Current)"
  }

  Write-Host "`nPods:" -ForegroundColor Cyan
  & $Kubectl -n stockflow get pods
  Write-Host "`nHPA:" -ForegroundColor Cyan
  & $Kubectl -n stockflow get hpa

  exit 0
} catch {
  Write-Host "`nECHEC: $($_.Exception.Message)" -ForegroundColor Red
  Show-Diagnostics
  exit 1
}
