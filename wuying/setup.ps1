# Muse x Wuying setup - run as Administrator
$ErrorActionPreference = "Continue"
Write-Host "=== Muse setup start ==="

# 1. Install OpenSSH Server
$cap = Get-WindowsCapability -Online | Where-Object Name -like 'OpenSSH.Server*'
if ($cap.State -ne 'Installed') {
  Write-Host "Installing OpenSSH Server..."
  Add-WindowsCapability -Online -Name $cap.Name | Out-Null
}
Start-Service sshd
Set-Service -Name sshd -StartupType Automatic
Write-Host "sshd running"

# 2. Firewall
if (-not (Get-NetFirewallRule -Name "OpenSSH-Server-In-TCP" -ErrorAction SilentlyContinue)) {
  New-NetFirewallRule -Name 'OpenSSH-Server-In-TCP' -DisplayName 'OpenSSH Server (sshd)' -Enabled True -Direction Inbound -Protocol TCP -Action Allow -LocalPort 22 | Out-Null
}

# 3. Create user muse (admin, key-only login)
$pw = -join ((48..57)+(65..90)+(97..122) | Get-Random -Count 24 | ForEach-Object {[char]$_})
$sec = ConvertTo-SecureString $pw -AsPlainText -Force
if (-not (Get-LocalUser -Name muse -ErrorAction SilentlyContinue)) {
  New-LocalUser -Name muse -Password $sec -PasswordNeverExpires | Out-Null
} else {
  Set-LocalUser -Name muse -Password $sec
}
Add-LocalGroupMember -Group Administrators -Member muse -ErrorAction SilentlyContinue
Write-Host "user muse ready"

# 4. Authorized key for administrators
$pub = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIHuDRjzZBMj2BbW1W80pEZY6+FdxH9m/OctoiJ+kll5J muse-wuying"
$akFile = "$env:ProgramData\ssh\administrators_authorized_keys"
Set-Content -Path $akFile -Value $pub -Encoding ascii
icacls $akFile /inheritance:r /grant "Administrators:F" /grant "SYSTEM:F" | Out-Null
Restart-Service sshd
Write-Host "key installed"

# 5. Tunnel key + reconnect loop
New-Item -ItemType Directory -Force -Path C:\muse | Out-Null
$tkey = @'
-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW
QyNTUxOQAAACCPd8a2J94OqJhFz7tZ73CvZR7rUJ4SfBuQIl7gOOWUCAAAAJBT44dCU+OH
QgAAAAtzc2gtZWQyNTUxOQAAACCPd8a2J94OqJhFz7tZ73CvZR7rUJ4SfBuQIl7gOOWUCA
AAAECDu9HwkHm2nktvWnDb4B5M6g1MFv4lRgZfiiSwG7ISJY93xrYn3g6omEXPu1nvcK9l
HutQnhJ8G5AiXuA45ZQIAAAADXd1eWluZy10dW5uZWw=
-----END OPENSSH PRIVATE KEY-----
'@
Set-Content -Path C:\muse\tunnel_key -Value $tkey -Encoding ascii
icacls C:\muse\tunnel_key /inheritance:r /grant "Administrators:F" /grant "SYSTEM:F" | Out-Null

$tunnelBat = @'
@echo off
:loop
ssh -N -o StrictHostKeyChecking=no -o ServerAliveInterval=30 -o ExitOnForwardFailure=yes -i C:\muse\tunnel_key -R 127.0.0.1:2222:localhost:22 -p 26159 tunnel@nl-ams06.altare.global
timeout /t 5 /nobreak >nul
goto loop
'@
Set-Content -Path C:\muse\tunnel.bat -Value $tunnelBat -Encoding ascii

# 6. Auto-start tunnel at boot as SYSTEM
$action = New-ScheduledTaskAction -Execute "cmd.exe" -Argument "/c C:\muse\tunnel.bat"
$trigger = New-ScheduledTaskTrigger -AtStartup
$principal = New-ScheduledTaskPrincipal -UserId "SYSTEM" -RunLevel Highest
Register-ScheduledTask -TaskName "MuseTunnel" -Action $action -Trigger $trigger -Principal $principal -Force | Out-Null

# 7. Start tunnel now
Start-Process cmd.exe -ArgumentList "/c C:\muse\tunnel.bat" -WindowStyle Hidden
Write-Host "=== DONE. Tunnel starting, tell Muse. ==="
Start-Sleep -Seconds 3
