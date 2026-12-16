param([switch]$Configure, [switch]$ConfigureOnly, [string]$Address)
$ErrorActionPreference = 'Stop'
$store = Join-Path $env:LOCALAPPDATA 'VieGym'
$file = Join-Path $store 'smtp.xml'
if ($Configure -or $ConfigureOnly -or !(Test-Path -LiteralPath $file)) {
    if (!$Address) { $address = Read-Host 'Gmail address' }
    Write-Host "VieGym SMTP - $address"
    if ($address -notmatch '^[a-zA-Z0-9.]+@gmail\.com$') { throw 'Invalid Gmail address' }
    $secret = Read-Host 'Gmail app password (16 characters, hidden)' -AsSecureString
    $temp = [pscredential]::new($address, $secret)
    $password = $temp.GetNetworkCredential().Password -replace '\s',''
    if ($password.Length -ne 16) { throw 'Expected 16 characters' }
    $credential = [pscredential]::new($address, (ConvertTo-SecureString $password -AsPlainText -Force))
    $null = New-Item -ItemType Directory -Force -Path $store
    $credential | Export-Clixml -LiteralPath $file
    if ($ConfigureOnly) { return }
}
$credential = Import-Clixml -LiteralPath $file
$env:MAIL_USERNAME = $credential.UserName
$env:MAIL_PASSWORD = $credential.GetNetworkCredential().Password
$env:MAIL_FROM = "VieGym <$env:MAIL_USERNAME>"
$env:SPRING_MAIL_TEST_CONNECTION = 'true'
Push-Location $PSScriptRoot
try {
    & .\mvnw.cmd spring-boot:run
} finally {
    Remove-Item Env:MAIL_PASSWORD -ErrorAction SilentlyContinue
    Pop-Location
}
