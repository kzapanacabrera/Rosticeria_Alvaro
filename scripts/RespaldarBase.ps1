param([string]$PostgresBin = 'C:/Program Files/PostgreSQL/18/bin')
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$settings = @{}
Get-Content -LiteralPath (Join-Path $projectRoot 'backend/.env') | ForEach-Object {
    if ($_ -match '^spring\.datasource\.(url|username|password)=(.*)$') { $settings[$matches[1]]=$matches[2].Trim() }
}
if ($settings.url -notmatch '^jdbc:postgresql://127\.0\.0\.1:5432/([^?]+)$') { throw 'Revisa la conexión local antes de respaldar.' }
$databaseName=$matches[1]
$backupDirectory=Join-Path $projectRoot 'backend/local-data/backups'
New-Item -ItemType Directory -Force -Path $backupDirectory | Out-Null
$backupPath=Join-Path $backupDirectory ('respaldo_'+[DateTime]::UtcNow.ToString('yyyyMMdd_HHmmss')+'_'+[Guid]::NewGuid().ToString('N').Substring(0,8)+'.dump')
$savedPassword=$env:PGPASSWORD
try {
    $env:PGPASSWORD=$settings.password
    & (Join-Path $PostgresBin 'pg_dump.exe') -w -h 127.0.0.1 -p 5432 -U $settings.username -d $databaseName -Fc -f $backupPath
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo completar el respaldo.' }
    & (Join-Path $PostgresBin 'pg_restore.exe') --list $backupPath | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo leer el respaldo generado.' }
    Write-Host "Respaldo guardado: $backupPath"
    Write-Host 'Incluye los datos y las fotos guardadas en PostgreSQL. Conserva otra copia en un lugar privado fuera de esta computadora.'
} finally { $env:PGPASSWORD=$savedPassword; $settings.Clear() }
