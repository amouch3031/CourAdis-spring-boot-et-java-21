param([SecureString] $MotDePasseAdmin)
$ErrorActionPreference = 'Stop'
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)
Set-Location -LiteralPath $PSScriptRoot
$mysql = 'C:\xampp\mysql\bin\mysql.exe'
if (!(Test-Path -LiteralPath $mysql)) { throw 'XAMPP introuvable sous C:\xampp.' }
$arguments = @('--host=127.0.0.1','--port=3306','--user=root','--batch','--skip-column-names','--default-character-set=utf8mb4')
function Invoke-CouradisSql([string] $sql) {
    $sortie = $sql | & $mysql @arguments
    if ($LASTEXITCODE -ne 0) { throw 'Echec SQL. Verifiez le service MySQL dans XAMPP.' }
    return $sortie
}
$configuration = Test-Path -LiteralPath 'config\xampp.properties'
$existants = Invoke-CouradisSql "SELECT count(*) FROM information_schema.tables WHERE table_schema IN ('couradis','couradis_demo');"
$utilisateurs = Invoke-CouradisSql "SELECT count(*) FROM mysql.user WHERE user IN ('couradis_app','couradis_demo');"
if ($existants -ne '0' -or $utilisateurs -ne '0') { throw 'Bases ou utilisateurs existants. Installation interrompue pour conserver les donnees.' }
if ($configuration) {
    $conf = ConvertFrom-StringData (Get-Content config/xampp.properties -Raw)
    $principal = $conf['couradis.mot-de-passe']
    $demo = $conf['couradis.demo-mot-de-passe']
    foreach ($valeur in @($principal,$demo,$conf['couradis.code-public'])) {
        if ($valeur -cnotmatch '^[a-f0-9]{32}$') { throw 'Configuration XAMPP non standard.' }
    }
} else {
    $principal=[guid]::NewGuid().ToString('N')
    $demo=[guid]::NewGuid().ToString('N')
    $invitation=[guid]::NewGuid().ToString('N')
}
New-Item -ItemType Directory -Path 'data' -Force | Out-Null
$secret = 'data/admin-local.xml'
if (!$MotDePasseAdmin) {
    if (Test-Path $secret) { throw 'Secret deja present. Fournir -MotDePasseAdmin pour une nouvelle installation.' }
    $MotDePasseAdmin = ConvertTo-SecureString ([guid]::NewGuid().ToString('N')) -AsPlainText -Force
    $generer = $true
}
if ($MotDePasseAdmin.Length -lt 16) { throw 'Minimum 16 caracteres.' }
# Format PBKDF2 pris en charge par MotDePasse.java.
$sel = [guid]::NewGuid().ToString('N')
$derive = [Security.Cryptography.Rfc2898DeriveBytes]::new(
    [Net.NetworkCredential]::new('', $MotDePasseAdmin).Password,
    [Text.Encoding]::UTF8.GetBytes($sel),1200000,[Security.Cryptography.HashAlgorithmName]::SHA256)
try { $hash = 'pbkdf2_sha256$1200000$' + $sel + '$' + [Convert]::ToBase64String($derive.GetBytes(32)) }
finally { $derive.Dispose() }
foreach ($base in @('couradis','couradis_demo')) {
    Invoke-CouradisSql "CREATE DATABASE IF NOT EXISTS $base CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    & $mysql @arguments "--database=$base" '--execute=source src/main/resources/schema-mariadb.sql'
    if ($LASTEXITCODE -ne 0) { throw "Echec de creation des tables dans $base." }
    $nombre=Invoke-CouradisSql "SELECT count(*) FROM information_schema.tables WHERE table_schema='$base';"
    if ($nombre -ne '25') { throw "Schema incomplet dans $base." }
}
if (!$configuration) {
New-Item -ItemType Directory -Path 'config' -Force | Out-Null
@("couradis.mot-de-passe=$principal","couradis.demo-mot-de-passe=$demo","couradis.code-public=$invitation") | Set-Content -LiteralPath 'config\xampp.properties' -Encoding Ascii
}
Invoke-CouradisSql "CREATE USER 'couradis_app'@'localhost' IDENTIFIED BY '$principal', 'couradis_demo'@'localhost' IDENTIFIED BY '$demo';"
# Des droits par table suffisent, y compris si le compte administrateur utilise d'autres bases.
foreach ($paire in @(@('couradis','couradis_app'),@('couradis_demo','couradis_demo'))) {
    $base=$paire[0]
    $utilisateur=$paire[1]
    $tables=Invoke-CouradisSql "SELECT TABLE_NAME FROM information_schema.tables WHERE table_schema='$base' AND table_type='BASE TABLE';"
    foreach ($table in $tables) {
        if ($table -notmatch '^[a-z_]+$') { throw 'Nom de table inattendu.' }
        Invoke-CouradisSql "GRANT SELECT,INSERT,UPDATE,DELETE ON $base.$table TO '$utilisateur'@'localhost';"
    }
    foreach ($vue in @('vue_cours','libres','ressources')) {
        Invoke-CouradisSql "GRANT SELECT ON $base.$vue TO '$utilisateur'@'localhost';"
    }
}
if ($generer) { $MotDePasseAdmin | Export-Clixml -Path $secret -NoClobber }
Invoke-CouradisSql @"
USE couradis;
START TRANSACTION;
$(Get-Content src/main/resources/catalogue-initial.sql -Raw -Encoding UTF8)
INSERT INTO accounts_user(email,first_name,last_name,role,password,date_joined,is_active,is_staff,is_superuser)
VALUES ('admin@coursadis.test','Administrateur','1','admin','$hash',UTC_TIMESTAMP(),1,0,0);
COMMIT;
"@
Write-Host 'XAMPP est configure. Double-cliquez sur Lancer.cmd.'
if ($generer) { Write-Host 'Administrateur : admin@coursadis.test. Acces initial chiffre dans data/admin-local.xml (voir README).' }
