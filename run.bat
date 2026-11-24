@echo off
rem Build and start Slotify, then open http://localhost:8080
cd /d "%~dp0"
javac -cp "lib/*" -d out src/*.java || exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" Main %*
