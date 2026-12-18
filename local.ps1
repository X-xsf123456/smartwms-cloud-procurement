param([switch]$TestOnly,[switch]$ServicesOnly)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$local=Join-Path $PSScriptRoot '.local'
$bin=Join-Path $local 'db8/mysql-8.4.11-winx64/bin'
$redis='D:/redis/Redis-x64-3.2.100/redis-server.exe'
if (!(Test-Path "$local/env.ps1")) { throw 'Local configuration missing. See docs/DEPLOYMENT.md' }
. "$local/env.ps1"
if (!$env:STORE_OTP_PREVIEW) { $env:STORE_OTP_PREVIEW='true' }
function Test-WmsPort([int]$Port) {
  $client=New-Object Net.Sockets.TcpClient
  try { $client.Connect('127.0.0.1',$Port); return $true } catch {return $false} finally {$client.Dispose()}
}
function Start-WmsProcess($Name,$Exe,$Params,$Dir){
  $process=Start-Process -FilePath $Exe -ArgumentList $Params -WorkingDirectory $Dir -WindowStyle Hidden -RedirectStandardOutput "$local/$Name.log" -RedirectStandardError "$local/$Name.err" -PassThru
  $process.Id | Set-Content "$local/$Name.pid"
}
if (!(Test-WmsPort 3308)){
  Start-WmsProcess mysql "$bin/mysqld.exe" "--no-defaults --datadir=`"$local/dbdata`" --bind-address=127.0.0.1 --port=3308 --mysqlx=OFF --console" $local
}
if (!(Test-WmsPort 6388)){
  Start-WmsProcess redis $redis "redis.conf" $local
}
foreach($port in 3308,6388){
  for ($i=0;$i -lt 40 -and !(Test-WmsPort $port);$i++){Start-Sleep -Milliseconds 500}
  if(!(Test-WmsPort $port)){throw "Service unavailable on $port. Check .local logs"}
}
if($ServicesOnly){return}
Push-Location smartwms-server
try {
  if($TestOnly){mvn.cmd -B -ntp test; if($LASTEXITCODE){throw 'Tests failed'};return}
  if(!(Test-WmsPort 8180)){
    mvn.cmd -B -ntp package -DskipTests
    if($LASTEXITCODE){throw 'Build failed'}
    $mailFile = Join-Path $local 'qq-smtp.xml'
    $profileFile = Join-Path $local 'mail-profile.txt'
    if (Test-Path -LiteralPath $profileFile) {
      $mailId = (Get-Content -LiteralPath $profileFile -Raw).Trim()
      if ($mailId -notmatch '^[0-9a-f]{32}$') { throw 'Invalid local mail profile' }
      $mailFile = Join-Path $env:LOCALAPPDATA "SmartWMS\mail\$mailId\qq-smtp.xml"
      if (!(Test-Path -LiteralPath $mailFile -PathType Leaf)) {
        throw 'Mail profile missing. Run scripts/configure-mail.ps1'
      }
    }
    $previous = @{}
    try {
      if (Test-Path -LiteralPath $mailFile) {
        $mail = Import-Clixml -LiteralPath $mailFile
        $settings = @{
          STORE_SMTP_HOST='smtp.qq.com'
          STORE_SMTP_PORT='465'
          STORE_SMTP_USER=$mail.UserName
          STORE_SMTP_FROM=$mail.UserName
          STORE_SMTP_PASSWORD=$mail.GetNetworkCredential().Password
          STORE_OTP_PREVIEW='false'
        }
        foreach ($key in $settings.Keys) {
          $previous[$key] = [Environment]::GetEnvironmentVariable($key)
          [Environment]::SetEnvironmentVariable($key, $settings[$key])
        }
      }
      Start-WmsProcess api java.exe '-Dfile.encoding=UTF-8 -jar target/smartwms-1.0.0.jar' (Get-Location).Path
    } finally {
      foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key,$previous[$key]) }
      Remove-Variable settings,mail -ErrorAction SilentlyContinue
    }
  }
} finally {Pop-Location}
if(!(Test-WmsPort 5188)){
  if(!(Test-Path smartwms-web/node_modules)){Push-Location smartwms-web; npm.cmd ci; Pop-Location}
  Start-WmsProcess web node.exe 'node_modules/vite/bin/vite.js' "$PSScriptRoot/smartwms-web"
}
if(!(Test-WmsPort 5190)){
  if(!(Test-Path smartwms-store/node_modules)){Push-Location smartwms-store; npm.cmd ci; Pop-Location}
  Start-WmsProcess store node.exe 'node_modules/vite/bin/vite.js' "$PSScriptRoot/smartwms-store"
}
foreach($port in 8180,5188,5190){
  for ($i=0;$i -lt 80 -and !(Test-WmsPort $port);$i++){Start-Sleep -Milliseconds 500}
  if(!(Test-WmsPort $port)){throw "Server unavailable on $port. Check .local logs"}
}
Write-Output 'SmartWMS http://127.0.0.1:5188 | Store http://127.0.0.1:5190'
