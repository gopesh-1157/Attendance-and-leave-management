@echo off
echo Starting ALM Application (Main) with JavaFX...

REM Set JavaFX paths
set JAVAFX_PATH=C:\Users\gopes\Downloads\openjfx-23.0.2_windows-x64_bin-sdk\javafx-sdk-23.0.2\lib
set CLASSPATH=bin;C:\Users\gopes\Downloads\db jar file\*;C:\Users\gopes\Downloads\slf4j-*

REM Run with JavaFX modules
java --module-path "%JAVAFX_PATH%" --add-modules javafx.controls,javafx.fxml -cp "%CLASSPATH%" com.alm.Main

pause
