@echo off
echo ========================================
echo Compilando Redguard Mod Manager
echo ========================================

REM Crear directorio de salida
if not exist "out" mkdir out
if not exist "out\classes" mkdir out\classes

REM Compilar todos los archivos Java
echo Compilando archivos Java...
javac -d out\classes -sourcepath src src\modManager\*.java src\redguard\*.java src\diff\*.java
if errorlevel 1 (
    echo Error al compilar!
    pause
    exit /b 1
)

REM Copiar recursos
echo Copiando recursos...
if not exist "out\classes\resources" mkdir out\classes\resources
copy resources\icon.png out\classes\resources\ >nul
copy src\logging.properties out\classes\ >nul
xcopy /E /I /Y src\META-INF out\classes\META-INF >nul

REM Crear JAR
echo Creando archivo JAR...
cd out\classes
jar cfm ..\RedguardModManager.jar META-INF\MANIFEST.MF modManager\*.class redguard\*.class diff\*.class resources\* logging.properties
cd ..\..

echo.
echo ========================================
echo Compilacion completada exitosamente!
echo JAR creado en: out\RedguardModManager.jar
echo ========================================
echo.
echo Para ejecutar: java -jar out\RedguardModManager.jar
pause

