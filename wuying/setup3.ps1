# Install cpolar on Wuying cloud PC - run as Administrator
$ErrorActionPreference = "Continue"
Write-Host "=== cpolar install ==="
Stop-Process -Name cloudflared -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path C:\muse\cpolar | Out-Null
$zip = "C:\muse\cpolar.zip"
Invoke-WebRequest -Uri "https://www.cpolar.com/static/downloads/releases/3.3.12/cpolar-stable-windows-amd64-setup.zip" -OutFile $zip -UseBasicParsing
Expand-Archive -Path $zip -DestinationPath C:\muse\cpolar -Force
Get-ChildItem C:\muse\cpolar -Recurse | Select-Object FullName
$exe = Get-ChildItem C:\muse\cpolar -Recurse -Filter "cpolar.exe" | Select-Object -First 1
$msi = Get-ChildItem C:\muse\cpolar -Recurse -Filter "*.msi" | Select-Object -First 1
$setup = Get-ChildItem C:\muse\cpolar -Recurse -Filter "*setup*.exe" | Select-Object -First 1
if ($exe) {
  Copy-Item $exe.FullName C:\muse\cpolar.exe -Force
  Write-Host "cpolar.exe ready at C:\muse\cpolar.exe"
} elseif ($msi) {
  Start-Process msiexec.exe -ArgumentList "/i",$msi.FullName,"/quiet","/norestart" -Wait
  Write-Host "msi installed"
} elseif ($setup) {
  Start-Process $setup.FullName -ArgumentList "/S" -Wait
  Write-Host "setup installed"
}
Write-Host "=== DONE install, tell Muse ==="
