@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $secret=Import-Clixml -LiteralPath 'data/admin-local.xml'; Set-Clipboard -Value ([Net.NetworkCredential]::new('', $secret).Password)"
if errorlevel 1 (
    echo Acces initial indisponible. Verifiez le compte Windows et le fichier data/admin-local.xml.
) else (
    echo admin@coursadis.test - Mot de passe initial copie dans le presse-papiers.
    echo Collez-le sur http://localhost:8080/connexion et changez-le depuis le profil.
    echo Pensez a vider le presse-papiers apres utilisation.
)
pause
