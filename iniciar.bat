@echo off
rem Code Analyzer - inicia o servidor e abre o navegador.
rem Na primeira vez, instala antes o que faltar (instalar.bat).
rem Opcoes: -Porta N  -SemNavegador
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\iniciar.ps1" %*
set CODIGO=%ERRORLEVEL%
if not "%CODIGO%"=="0" pause
exit /b %CODIGO%
