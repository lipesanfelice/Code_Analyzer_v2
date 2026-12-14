@echo off
rem Code Analyzer - instalador para Windows.
rem Instala JDK 21, Python + pytest + coverage, Node.js 22 e Go, e compila o programa.
rem Opcoes: -Sim (sem perguntas)  -SemChave  -SemCompilar
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\instalar.ps1" %*
set CODIGO=%ERRORLEVEL%
echo.
pause
exit /b %CODIGO%
