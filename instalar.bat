@echo off
rem Code Analyzer - instalador para Windows.
rem Instala JDK 21, Python + pytest + coverage, Node.js 22, Go e Ollama (IA local),
rem compila o programa e cria o atalho "Code Analyzer".
rem Opcoes: -Sim (sem perguntas)  -Ollama  -SemIa  -SemCompilar  -SemAtalho
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\instalar.ps1" %*
set CODIGO=%ERRORLEVEL%
echo.
pause
exit /b %CODIGO%
