# Checks sign-in and sign-out against a running local backend. Asks for the password and shows no secrets.
param([string]$LoginName = 'officer_demo', [int]$Port = 8081)
$ErrorActionPreference = 'Stop'
# In a UTF-8 console, the web request progress bar doubles the Japanese characters it covers.
$ProgressPreference = 'SilentlyContinue'
$session = "http://127.0.0.1:$Port/api/v1/session"
$cookies = New-Object Microsoft.PowerShell.Commands.WebRequestSession

function Send([string]$Method, [string]$Uri, [string]$Token, $Body) {
    $request = @{ Method = $Method; Uri = $Uri; WebSession = $cookies; UseBasicParsing = $true }
    if ($Token) { $request.Headers = @{ 'X-CSRF-TOKEN' = $Token } }
    if ($Body) {
        $request.ContentType = 'application/json'
        $request.Body = [Text.Encoding]::UTF8.GetBytes((ConvertTo-Json $Body))
    }
    try { $response = Invoke-WebRequest @request } catch {
        if (-not $_.Exception.Response) { throw }
        return [pscustomobject]@{ Status = [int]$_.Exception.Response.StatusCode; Data = $null }
    }
    $text = [Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())
    [pscustomobject]@{ Status = [int]$response.StatusCode; Data = $(if ($text) { ConvertFrom-Json $text }) }
}

function Confirm-Result([string]$Step, [bool]$Passed, [string]$Detail) {
    Write-Host ('{0}  {1} {2}' -f $(if ($Passed) { 'OK    ' } else { 'FAILED' }), $Step, $Detail)
    if (-not $Passed) { exit 1 }
}

[Console]::OutputEncoding = [Text.Encoding]::UTF8
$state = Send GET $session
Confirm-Result 'Signed out at first' ($state.Status -eq 200 -and -not $state.Data.signedIn)

$password = (New-Object Net.NetworkCredential('', (Read-Host "Password for $LoginName" -AsSecureString))).Password
$login = Send POST $session $state.Data.csrfToken @{ loginName = $LoginName; password = $password }
$password = $null
Confirm-Result 'Sign in' ($login.Status -eq 200) "(HTTP $($login.Status))"
$officer = $login.Data.officer
Confirm-Result 'Officer' ($officer.role -eq 'SECURITY_OFFICER') "$($officer.name.en) / $($officer.name.ja)"

$state = Send GET $session
Confirm-Result 'Still signed in on the next request' ([bool]$state.Data.signedIn)
$logout = Send DELETE $session $login.Data.csrfToken
Confirm-Result 'Sign out' ($logout.Status -eq 204) "(HTTP $($logout.Status))"
$denied = Send GET "http://127.0.0.1:$Port/api/v1/reviews"
Confirm-Result 'Protected API refuses access afterwards' ($denied.Status -eq 401) "(HTTP $($denied.Status))"
