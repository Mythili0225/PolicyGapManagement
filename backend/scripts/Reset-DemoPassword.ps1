# Replaces the password of officer_demo in the local database. Changes nothing else and never shows a password.
$ErrorActionPreference = 'Stop'

function Read-Password([string]$Prompt) {
    (New-Object Net.NetworkCredential('', (Read-Host $Prompt -AsSecureString))).Password
}

$password = Read-Password 'New password for officer_demo, at least 12 characters'
if ($password.Length -lt 12) { throw 'The password needs at least 12 characters. Nothing was changed.' }
if ($password -cne (Read-Password 'Repeat the password')) { throw 'The passwords do not match. Nothing was changed.' }

Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    # An environment variable never appears in a command line.
    $env:NEW_DEMO_OFFICER_PASSWORD = $password
    .\mvnw.cmd -q -B -ntp spring-boot:test-run '-Dspring-boot.run.main-class=com.policygapmanagement.sampledata.ResetDemoPassword'
    if ($LASTEXITCODE -ne 0) { throw 'The reset failed. See the message above.' }
} finally {
    Remove-Item Env:NEW_DEMO_OFFICER_PASSWORD -ErrorAction SilentlyContinue
    $password = $null
    Pop-Location
}
