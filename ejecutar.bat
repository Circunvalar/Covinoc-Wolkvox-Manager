@echo off
REM Abre Covinoc Wolkvox Manager: inicia el servidor y abre la página en el navegador.
REM La primera vez compila la aplicación (necesita Maven).
cd /d "%~dp0"
set JAR=target\covinoc-wolkvox-manager-4.10.1-runner.jar

if not exist "%JAR%" (
    echo Compilando la aplicacion por primera vez...
    call mvn -q package -DskipTests
    if errorlevel 1 (
        echo No se pudo compilar. Revisa que Java 21 y Maven esten instalados.
        pause
        exit /b 1
    )
)

echo Iniciando Covinoc Wolkvox Manager en http://localhost:8080 ...
echo (Cierra esta ventana o presiona Ctrl+C para detenerla)
start "" /b cmd /c "timeout /t 6 /nobreak >nul & start http://localhost:8080"
java -jar "%JAR%"
if errorlevel 1 pause
