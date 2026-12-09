$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Push-Location (Join-Path $projectRoot 'frontend')
try {
    & npm.cmd run build
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo construir la web.' }
    & npm.cmd run lint
    if ($LASTEXITCODE -ne 0) { throw 'La revisión de la web encontró errores.' }
    & npm.cmd run format:check
    if ($LASTEXITCODE -ne 0) { throw 'Hay archivos con formato pendiente.' }
    & npm.cmd test
    if ($LASTEXITCODE -ne 0) { throw 'Fallaron las pruebas de la web.' }
} finally { Pop-Location }
Push-Location (Join-Path $projectRoot 'backend')
try {
    & mvn.cmd -B clean verify
    if ($LASTEXITCODE -ne 0) { throw 'No se generó una entrega validada.' }
} finally { Pop-Location }
Write-Host 'Entrega preparada en backend/target/spiedo-backend-0.0.1-SNAPSHOT.jar.'
Write-Host 'Para iniciar: .\scripts\IniciarSistema.ps1. No se dejó ningún servidor en ejecución.'
