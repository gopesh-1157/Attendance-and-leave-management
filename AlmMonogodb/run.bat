@echo off
echo ================================================
echo  ALM System — Build ^& Run
echo ================================================

set JAVAFX_PATH=C:\Users\gopes\Downloads\openjfx-23.0.2_windows-x64_bin-sdk\javafx-sdk-23.0.2\lib
set DB_JARS=C:\Users\gopes\Downloads\db jar file\*
set SLF4J=C:\Users\gopes\Downloads\slf4j-*
set CLASSPATH=bin;%DB_JARS%;%SLF4J%
set JAVAFX_CP=%JAVAFX_PATH%\*

echo [1/2] Compiling (targeting Java 23)...
cmd /c "cd src & dir /S /B *.java > ..\all_sources.txt"
javac --release 23 -d bin -cp "%JAVAFX_CP%;%DB_JARS%;%SLF4J%" "@all_sources.txt"

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo ERROR: Compilation failed! See errors above.
    pause
    exit /b 1
)

echo [2/2] Starting ALM Application...
java --module-path "%JAVAFX_PATH%" --add-modules javafx.controls,javafx.fxml -cp "%CLASSPATH%" com.alm.Launcher

pause
