# Adds the fictional demo records to the local database. Safe to run again: existing records and
# the existing password are kept. Asks for the password unless DEMO_OFFICER_PASSWORD is already set.
$ErrorActionPreference = 'Stop'
$supplied = Test-Path Env:DEMO_OFFICER_PASSWORD

function Read-Password([string]$Prompt) {
    (New-Object Net.NetworkCredential('', (Read-Host $Prompt -AsSecureString))).Password
}

if (-not $supplied) {
    $password = Read-Password 'New password for officer_demo, at least 12 characters (empty if already registered)'
    if ($password) {
        if ($password -cne (Read-Password 'Repeat the password')) { throw 'The passwords do not match.' }
        # An environment variable never appears in a command line.
        $env:DEMO_OFFICER_PASSWORD = $password
    }
}

Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    .\mvnw.cmd -q -B -ntp spring-boot:test-run '-Dspring-boot.run.main-class=com.policygapmanagement.sampledata.RegisterSampleData'
    if ($LASTEXITCODE -ne 0) { throw 'Registration failed. See the message above.' }
} finally {
    Pop-Location
    if (-not $supplied) { Remove-Item Env:DEMO_OFFICER_PASSWORD -ErrorAction SilentlyContinue }
}
