param([switch]$RedLocal)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$backendPath = Join-Path $projectRoot 'backend'
$jarPath = Join-Path $backendPath 'target/spiedo-backend-0.0.1-SNAPSHOT.jar'
$configurationPath = Join-Path $backendPath '.env'
if (-not (Test-Path -LiteralPath $jarPath)) { throw 'Ejecuta primero .\scripts\PrepararEntrega.ps1.' }
if (-not (Test-Path -LiteralPath $configurationPath)) { throw 'Falta backend/.env con la conexión privada.' }
$applicationPort = 18081
Get-Content -LiteralPath $configurationPath | ForEach-Object {
    if ($_ -match '^server\.port=(\d+)$') { $applicationPort = [int]$matches[1] }
}
if (Get-NetTCPConnection -LocalPort $applicationPort -State Listen -ErrorAction SilentlyContinue) {
    throw "El puerto $applicationPort ya tiene un servidor. Detén tu ejecución anterior con Ctrl+C antes de iniciar otra."
}
$listenAddress = if ($RedLocal) { '0.0.0.0' } else { '127.0.0.1' }
Write-Host "Abre http://127.0.0.1:$applicationPort. Para detener el sistema usa Ctrl+C."
Push-Location $backendPath
try { & java -jar $jarPath "--server.port=$applicationPort" "--server.address=$listenAddress" '--spiedo.demo=false' }
finally { Pop-Location }
