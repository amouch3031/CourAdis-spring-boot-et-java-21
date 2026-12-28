@echo off
setlocal
cd /d "%~dp0"
for /d %%D in ("%ProgramFiles%\Java\jdk-21*") do if exist "%%D\bin\javac.exe" set "JAVA_HOME=%%D"
set "MAVEN=mvn.cmd"
for /d %%M in ("%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.*") do (
    for /d %%H in ("%%M\*") do if exist "%%H\bin\mvn.cmd" set "MAVEN=%%H\bin\mvn.cmd"
)
set "MAVEN_OPTS=%MAVEN_OPTS% -Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NONE"
call "%MAVEN%" -B -ntp package
if errorlevel 1 (
    echo Echec de la compilation. Verifiez Java 21, Maven et les messages ci-dessus.
    pause
    exit /b 1
)
echo CoursAdis est pret. Lancez Lancer.cmd ou Demonstration.cmd.
pause
