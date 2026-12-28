@echo off
setlocal
cd /d "%~dp0"
set "JAVA=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"
for /d %%D in ("%ProgramFiles%\Java\jdk-21*") do if exist "%%D\bin\java.exe" set "JAVA=%%D\bin\java.exe"
if not exist "target\coursadis.jar" (
    echo Compilation requise. Lancez Compiler.cmd puis relancez CoursAdis.
    pause
    exit /b 1
)
if not exist "config\xampp.properties" (
    call "%~dp0Installer-XAMPP.cmd"
    if not exist "config\xampp.properties" exit /b 1
)
powershell.exe -NoProfile -Command "$c=New-Object Net.Sockets.TcpClient; try { $c.Connect('127.0.0.1',3306) } catch { exit 1 } finally { $c.Dispose() }"
if errorlevel 1 (
    echo Ouvrez XAMPP et cliquez sur Start a cote de MySQL, puis relancez CoursAdis.
    pause
    exit /b 1
)
echo.
echo   CoursAdis - Application locale
if /i not "%~1"=="demo" echo   Apres le demarrage, ouvrez http://localhost:8080/connexion
echo   Gardez cette fenetre ouverte. Utilisez Ctrl+C pour arreter le serveur.
echo.
if /i "%~1"=="demo" goto demonstration
"%JAVA%" -jar target\coursadis.jar --spring.main.banner-mode=off
if errorlevel 1 pause
exit /b

:demonstration
echo   Demonstration sur http://127.0.0.1:8081/connexion
echo   Choisissez Eleve, Professeur ou Administrateur.
echo   Les exemples sont stockes dans couradis_demo.
"%JAVA%" -jar target\coursadis.jar --spring.main.banner-mode=off --spring.profiles.active=demo --server.address=127.0.0.1 --server.port=8081
if errorlevel 1 pause
