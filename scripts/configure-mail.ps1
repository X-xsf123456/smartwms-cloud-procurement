param([string]$Mailbox)
$ErrorActionPreference = 'Stop'
if (!$Mailbox) { $Mailbox = Read-Host 'QQ mailbox' }
if ($Mailbox -notmatch '^[a-zA-Z0-9._-]+@qq\.com$') { throw 'Enter a valid QQ mailbox' }
$folder = Join-Path (Split-Path $PSScriptRoot) '.local'
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$secret = Read-Host 'QQ SMTP authorization code' -AsSecureString
if (!$secret.Length) { throw 'Authorization code required' }
# Windows encrypts the credential for this Windows user and machine.
$credential = [PSCredential]::new($Mailbox, $secret)
$profileFile = Join-Path $folder 'mail-profile.txt'
$id = if (Test-Path -LiteralPath $profileFile) {
  (Get-Content -LiteralPath $profileFile -Raw).Trim()
} else { [Guid]::NewGuid().ToString('N') }
if ($id -notmatch '^[0-9a-f]{32}$') { throw 'Invalid local mail profile' }
$private = Join-Path $env:LOCALAPPDATA "SmartWMS\mail\$id"
New-Item -ItemType Directory -Force -Path $private | Out-Null
$credential | Export-Clixml -LiteralPath (Join-Path $private 'qq-smtp.xml')
$id | Set-Content -LiteralPath $profileFile -Encoding ascii
Write-Output 'Encrypted QQ SMTP configuration saved'
