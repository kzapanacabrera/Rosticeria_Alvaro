$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
foreach ($command in @('java', 'mvn.cmd', 'node', 'npm.cmd')) {
    if (-not (Get-Command $command -ErrorAction SilentlyContinue)) {
        throw "Falta $command. Instala Java 21, Maven y Node.js 24 segun INSTALACION_EN_EL_NEGOCIO.md y abre otra terminal."
    }
}
$privateSettings = Join-Path $projectRoot 'backend/.env'
if (-not (Test-Path -LiteralPath $privateSettings)) {
    Copy-Item -LiteralPath (Join-Path $projectRoot 'backend/.env.example') -Destination $privateSettings
    Write-Host 'Se creo backend/.env con valores ficticios. Configura la conexion antes de iniciar el sistema.'
} else {
    Write-Host 'Se conserva backend/.env sin modificar sus credenciales.'
}
Push-Location (Join-Path $projectRoot 'frontend')
try {
    & npm.cmd ci
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron instalar las dependencias de la web.' }
} finally { Pop-Location }
& (Join-Path $PSScriptRoot 'PrepararEntrega.ps1')
Write-Host 'Instalacion preparada. Restaura tu base y configura backend/.env antes de abrir el sistema.'
Write-Host 'Inicio diario: .\scripts\IniciarSistema.ps1. No se dejo ningun servidor ejecutandose.'
