# Funções e variáveis compartilhadas por instalar.ps1 e iniciar.ps1 (Windows).
# Uso: . "$PSScriptRoot\ambiente.ps1"
# Compatível com o Windows PowerShell 5.1 (que já vem no Windows 10 e 11).

$Raiz = Split-Path -Parent $PSScriptRoot
$Ferramentas = Join-Path $Raiz '.ferramentas'
$Venv = Join-Path $Ferramentas 'python'
$Jar = Join-Path $Raiz 'app\build\libs\code-analyzer.jar'

$JavaMinimo = 21
$NodeMinimo = 22
$GoMinimo = 21      # Go 1.21
$PythonMinimo = 9   # Python 3.9

$ProgressPreference = 'SilentlyContinue'   # a barra de progresso deixa os downloads muito lentos
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
try { [Console]::OutputEncoding = [Text.Encoding]::UTF8 } catch { }

function Escrever-Titulo([string]$Texto) { Write-Host ""; Write-Host "==> $Texto" -ForegroundColor Cyan }
function Escrever-Ok([string]$Texto) { Write-Host "  [ok] $Texto" -ForegroundColor Green }
function Escrever-Aviso([string]$Texto) { Write-Host "  [!]  $Texto" -ForegroundColor Yellow }
function Escrever-Erro([string]$Texto) { Write-Host "  [x]  $Texto" -ForegroundColor Red }

# Cita um argumento segundo as regras do Windows (CommandLineToArgvW).
function Citar-Argumento([string]$Arg) {
    if ($Arg -and $Arg -notmatch '[\s"]') { return $Arg }
    $r = '"'; $barras = 0
    foreach ($ch in $Arg.ToCharArray()) {
        if ($ch -eq '\') { $barras++ }
        elseif ($ch -eq '"') { $r += ('\' * (2 * $barras + 1)) + '"'; $barras = 0 }
        else { $r += ('\' * $barras) + $ch; $barras = 0 }
    }
    return $r + ('\' * (2 * $barras)) + '"'
}

# Executa um programa e devolve o código de saída e a saída (stdout + stderr) como texto.
# Usa System.Diagnostics.Process para não depender das particularidades do PowerShell 5.1
# com a saída de erro de programas nativos.
function Executar([string]$Programa, [string[]]$Argumentos = @()) {
    try {
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = $Programa
        $psi.Arguments = (@($Argumentos) | ForEach-Object { Citar-Argumento $_ }) -join ' '
        $psi.UseShellExecute = $false
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $psi.CreateNoWindow = $true
        $p = [System.Diagnostics.Process]::Start($psi)
        $saida = $p.StandardOutput.ReadToEndAsync()
        $erros = $p.StandardError.ReadToEnd()
        $p.WaitForExit()
        return [pscustomobject]@{ Codigo = $p.ExitCode; Texto = ($saida.Result + $erros).Trim() }
    } catch {
        return [pscustomobject]@{ Codigo = -1; Texto = '' }
    }
}

function Existe-Comando([string]$Nome) {
    return [bool](Get-Command $Nome -ErrorAction SilentlyContinue)
}

# Coloca no PATH desta sessão as ferramentas instaladas pelo instalar.ps1.
function Carregar-Ambiente {
    $caminhos = @()
    if (Test-Path (Join-Path $Ferramentas 'jdk\bin\java.exe')) {
        $env:JAVA_HOME = Join-Path $Ferramentas 'jdk'
    }
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
        $caminhos += (Join-Path $env:JAVA_HOME 'bin')
    }
    if (Test-Path (Join-Path $Ferramentas 'node\node.exe')) { $caminhos += (Join-Path $Ferramentas 'node') }
    if (Test-Path (Join-Path $Ferramentas 'go\bin\go.exe')) { $caminhos += (Join-Path $Ferramentas 'go\bin') }
    if (Test-Path (Join-Path $Venv 'Scripts\python.exe')) { $caminhos += (Join-Path $Venv 'Scripts') }
    if ($caminhos.Count -gt 0) {
        $env:PATH = (($caminhos + ($env:PATH -split ';')) | Where-Object { $_ } | Select-Object -Unique) -join ';'
    }
    if (-not $env:JAVA_HOME) {
        $javac = Get-Command javac -ErrorAction SilentlyContinue
        if ($javac) { $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $javac.Source) }
    }
}

function Versao-Java {
    if (-not (Existe-Comando 'java') -or -not (Existe-Comando 'javac')) { return 0 }
    $m = [regex]::Match((Executar 'javac' @('-version')).Texto, 'javac (\d+)')
    if ($m.Success) { return [int]$m.Groups[1].Value } else { return 0 }
}

function Versao-Node {
    if (-not (Existe-Comando 'node')) { return 0 }
    $m = [regex]::Match((Executar 'node' @('--version')).Texto, '^v(\d+)')
    if ($m.Success) { return [int]$m.Groups[1].Value } else { return 0 }
}

function Versao-Go {
    if (-not (Existe-Comando 'go')) { return 0 }
    $m = [regex]::Match((Executar 'go' @('env', 'GOVERSION')).Texto, 'go1\.(\d+)')
    if ($m.Success) { return [int]$m.Groups[1].Value } else { return 0 }
}

# Caminho de um python.exe de verdade com a versão mínima (o atalho da Microsoft Store não conta).
function Encontrar-Python {
    $script = "import sys; print(sys.executable if sys.version_info >= (3, $PythonMinimo) else '')"
    $candidatos = @(@{ P = 'py'; A = @('-3') }, @{ P = 'python'; A = @() }, @{ P = 'python3'; A = @() })
    Get-ChildItem "$env:LOCALAPPDATA\Programs\Python\Python3*\python.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | ForEach-Object { $candidatos += @{ P = $_.FullName; A = @() } }
    foreach ($c in $candidatos) {
        $r = Executar $c.P ($c.A + @('-c', $script))
        $exe = ($r.Texto -split "`r?`n")[-1].Trim()
        if ($r.Codigo -eq 0 -and $exe -and (Test-Path $exe)) { return $exe }
    }
    return $null
}

function Python-Com-Pytest {
    $py = Join-Path $Venv 'Scripts\python.exe'
    if (-not (Test-Path $py)) { $py = Encontrar-Python }
    if (-not $py) { return $false }
    return (Executar $py @('-c', 'import pytest, coverage')).Codigo -eq 0
}
