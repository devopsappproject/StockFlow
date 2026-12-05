param(
  [string]$BaseUrl = "http://localhost:8080",
  [int]$DurationSeconds = 120,
  [int]$Concurrency = 20
)

$ErrorActionPreference = "Stop"

if ($DurationSeconds -lt 1) {
  throw "DurationSeconds doit etre superieur ou egal a 1."
}
if ($Concurrency -lt 1) {
  throw "Concurrency doit etre superieur ou egal a 1."
}

Add-Type -AssemblyName System.Net.Http

$end = (Get-Date).AddSeconds($DurationSeconds)
$paths = @("/", "/produits", "/login")

Write-Host "Load test $BaseUrl pendant $DurationSeconds s (concurrence $Concurrency)"

$worker = {
  param($BaseUrl, $EndTicks, $Paths)

  $handler = New-Object System.Net.Http.HttpClientHandler
  $handler.AllowAutoRedirect = $true
  $client = New-Object System.Net.Http.HttpClient($handler)
  $client.Timeout = [TimeSpan]::FromSeconds(5)

  $end = [DateTime]::FromBinary($EndTicks)
  $count = 0

  while ((Get-Date) -lt $end) {
    foreach ($path in $Paths) {
      try {
        $response = $client.GetAsync("$BaseUrl$path").GetAwaiter().GetResult()
        $response.Dispose()
        $count++
      } catch {
      }
    }
  }

  $client.Dispose()
  $count
}

$sessionState = [System.Management.Automation.Runspaces.InitialSessionState]::CreateDefault()
$pool = [runspacefactory]::CreateRunspacePool(1, $Concurrency, $sessionState, $Host)
$pool.Open()

$handles = @()
for ($i = 0; $i -lt $Concurrency; $i++) {
  $powershell = [powershell]::Create()
  $powershell.RunspacePool = $pool
  [void]$powershell.AddScript($worker).AddArgument($BaseUrl).AddArgument($end.ToBinary()).AddArgument($paths)
  $handles += [pscustomobject]@{
    PowerShell = $powershell
    Async = $powershell.BeginInvoke()
  }
}

$total = 0
foreach ($handle in $handles) {
  try {
    $results = $handle.PowerShell.EndInvoke($handle.Async)
    foreach ($value in $results) {
      if ($value -is [int] -or $value -is [long]) {
        $total += [int]$value
      }
    }
  } catch {
  } finally {
    $handle.PowerShell.Dispose()
  }
}

$pool.Close()
$pool.Dispose()

Write-Host "Requetes envoyees: $total"
