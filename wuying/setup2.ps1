# Muse x Wuying tunnel v2 (Cloudflare) - run as Administrator
$ErrorActionPreference = "Continue"
Write-Host "=== tunnel v2 start ==="
New-Item -ItemType Directory -Force -Path C:\muse | Out-Null
$cf = "C:\muse\cloudflared.exe"
if (-not (Test-Path $cf)) {
  Write-Host "downloading cloudflared..."
  $url = "https://gh-proxy.com/https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe"
  Invoke-WebRequest -Uri $url -OutFile $cf -UseBasicParsing
}
Write-Host "cloudflared ready"

$loop = @'
$ErrorActionPreference = "Continue"
while ($true) {
  $log = "C:\muse\cf.log"
  if (Test-Path $log) { Remove-Item $log -Force }
  $p = Start-Process -FilePath "C:\muse\cloudflared.exe" -ArgumentList "tunnel","--protocol","http2","--url","tcp://localhost:22","--logfile",$log -PassThru -WindowStyle Hidden
  $hostName = $null
  for ($i=0; $i -lt 60; $i++) {
    Start-Sleep -Seconds 2
    if (Test-Path $log) {
      $m = Select-String -Path $log -Pattern "([a-z0-9-]+\.trycloudflare\.com)" | Select-Object -First 1
      if ($m) { $hostName = $m.Matches[0].Groups[1].Value; break }
    }
    if ($p.HasExited) { break }
  }
  if ($hostName) {
    Write-Host "TUNNEL: $hostName"
    try { Invoke-RestMethod -Uri "https://ntfy.sh/qing-wuying-7f3k9x2m" -Method Post -Body $hostName | Out-Null } catch {}
    # republish every 10 min while alive
    while (-not $p.HasExited) {
      Start-Sleep -Seconds 600
      try { Invoke-RestMethod -Uri "https://ntfy.sh/qing-wuying-7f3k9x2m" -Method Post -Body $hostName | Out-Null } catch {}
    }
  }
  Start-Sleep -Seconds 5
}
'@
Set-Content -Path C:\muse\tunnel2.ps1 -Value $loop -Encoding ascii

$action = New-ScheduledTaskAction -Execute "powershell.exe" -Argument "-ExecutionPolicy Bypass -WindowStyle Hidden -File C:\muse\tunnel2.ps1"
$trigger = New-ScheduledTaskTrigger -AtStartup
$principal = New-ScheduledTaskPrincipal -UserId "SYSTEM" -RunLevel Highest
Register-ScheduledTask -TaskName "MuseTunnel2" -Action $action -Trigger $trigger -Principal $principal -Force | Out-Null
Unregister-ScheduledTask -TaskName "MuseTunnel" -Confirm:$false -ErrorAction SilentlyContinue
Get-Process ssh -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

Start-Process powershell.exe -ArgumentList "-ExecutionPolicy Bypass -File C:\muse\tunnel2.ps1"
Write-Host "=== DONE v2, tunnel window opened, tell Muse ==="
