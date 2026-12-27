# Prepares local credentials and the restricted PostgreSQL accounts. Safe to run again:
# existing files are kept, and the account passwords are set to match backend/.env.
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$compose = Join-Path (Split-Path $backend -Parent) 'docker/compose.yaml'
$envFile = Join-Path $backend '.env'
$localConfig = Join-Path $backend 'src/main/resources/application-local.yml'

function New-LocalPassword {
    $bytes = New-Object byte[] 24
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

if (Test-Path $envFile) {
    Write-Host 'Keeping existing backend/.env'
} else {
    $lines = Get-Content (Join-Path $backend '.env.example') | Where-Object { $_ -notmatch '^#' } | ForEach-Object {
        if ($_ -match '^(DB_\w+_PASSWORD)=') { "$($Matches[1])=$(New-LocalPassword)" } else { $_ }
    }
    [IO.File]::WriteAllLines($envFile, [string[]]$lines)
    Write-Host 'Created backend/.env with random passwords'
}

if (Test-Path $localConfig) {
    Write-Host 'Keeping existing application-local.yml'
} else {
    Copy-Item (Join-Path $backend 'application-local.example.yml') $localConfig
    Write-Host 'Created application-local.yml'
}

$values = @{}
Get-Content $envFile | Where-Object { $_ -match '^\w+=' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    $values[$name] = $value.Trim()
}
foreach ($name in 'DB_APP_PASSWORD', 'DB_MIGRATION_PASSWORD') {
    # Letters and digits only, so the values need no escaping in SQL or properties files.
    if ($values[$name] -notmatch '^[A-Za-z0-9]{20,}$') {
        throw "$name in backend/.env must be at least 20 letters and digits."
    }
}

# Passwords go through standard input so they never appear in a command line.
$OutputEncoding = New-Object Text.ASCIIEncoding
$sql = @(
    "\set app_password '$($values['DB_APP_PASSWORD'])'"
    "\set migration_password '$($values['DB_MIGRATION_PASSWORD'])'"
    [IO.File]::ReadAllText((Join-Path $PSScriptRoot 'local-roles.sql'))
) -join "`n"
$sql | docker compose -f $compose exec -T postgres sh -c 'psql -q -U $POSTGRES_USER -d $POSTGRES_DB'
if ($LASTEXITCODE -ne 0) { throw 'Could not configure the database accounts. Is the postgres container running?' }
Write-Host 'Configured policygap_migrator and policygap_app'
