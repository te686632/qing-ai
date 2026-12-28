# Install ngrok on Wuying cloud PC
$ErrorActionPreference = "Continue"
Write-Host "=== ngrok install ==="
New-Item -ItemType Directory -Force -Path C:\muse | Out-Null
Invoke-WebRequest -Uri "https://bin.equinox.io/c/bNyj1mQVY4c/ngrok-v3-stable-windows-amd64.zip" -OutFile C:\muse\ngrok.zip -UseBasicParsing
Expand-Archive -Path C:\muse\ngrok.zip -DestinationPath C:\muse -Force
& C:\muse\ngrok.exe version
Write-Host "=== DONE ngrok, tell Muse ==="
