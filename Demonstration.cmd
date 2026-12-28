@echo off
setlocal
cd /d "%~dp0"
set "URL=http://127.0.0.1:8081/connexion"
rem Un deuxieme double-clic ouvre la session existante.
powershell.exe -NoProfile -Command "try { $p=Invoke-WebRequest -UseBasicParsing $env:URL -TimeoutSec 4; if ($p.Content.Contains('roles-demo')) { exit 0 } } catch {} ; exit 1"
if not errorlevel 1 (
    start "" "%URL%"
    exit /b 0
)
rem Ouvrir le navigateur lorsque la page des roles est disponible.
start "" /min powershell.exe -NoProfile -WindowStyle Hidden -Command "for ($i=0; $i -lt 60; $i++) { Start-Sleep -Seconds 1; try { $p=Invoke-WebRequest -UseBasicParsing $env:URL -TimeoutSec 4; if ($p.Content.Contains('roles-demo')) { Start-Process $env:URL; break } } catch {} }"
call "%~dp0Lancer.cmd" demo
