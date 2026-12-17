# Funções e variáveis compartilhadas por instalar.ps1 e iniciar.ps1 (Windows).
# Uso: . "$PSScriptRoot\ambiente.ps1"
# Compatível com o Windows PowerShell 5.1 (que já vem no Windows 10 e 11).

$Raiz = Split-Path -Parent $PSScriptRoot
$Ferramentas = Join-Path $Raiz '.ferramentas'
$Venv = Join-Path $Ferramentas 'python'
$Jar = Join-Path $Raiz 'app\build\libs\code-analyzer.jar'
$MarcaInstalado = Join-Path $Ferramentas 'instalado'   # criado pelo instalar.ps1 ao terminar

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

# A pasta tem o código-fonte (clone do repositório) ou só o programa pronto (pacote de uma versão)?
function Tem-Codigo-Fonte {
    return ((Test-Path (Join-Path $Raiz 'gradlew.bat')) -and (Test-Path (Join-Path $Raiz 'app\src')))
}

# Compila o programa (bootJar) com o Gradle do projeto; devolve $true se deu certo
function Compilar {
    Push-Location $Raiz
    try {
        # Out-Host: a saída do Gradle vai para a tela, não para o valor devolvido
        & (Join-Path $Raiz 'gradlew.bat') --no-daemon -q bootJar | Out-Host
        return ($LASTEXITCODE -eq 0)
    } finally {
        Pop-Location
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

# ----------------------------------------------------------------- IA (Ollama)
$ArqEnv = Join-Path $Raiz '.env'
$ModeloOllamaPadrao = 'qwen2.5-coder:7b'

# Valor de uma configuração: variável de ambiente ou, se não houver, arquivo .env
function Config-Ia([string]$Nome) {
    $valor = [Environment]::GetEnvironmentVariable($Nome)
    if (-not $valor -and (Test-Path $ArqEnv)) {
        foreach ($linha in [IO.File]::ReadAllLines($ArqEnv)) {
            if ($linha -match "^\s*$([regex]::Escape($Nome))\s*=\s*(.*)$") { $valor = $Matches[1].Trim().Trim('"') }
        }
    }
    if ($valor) { return $valor } else { return '' }
}

# Provedor de IA em uso, com a mesma regra do programa: IA_PROVEDOR; se vazio, "personalizado"
# quando há IA_BASE_URL, "groq" quando há uma chave de API e "ollama" nos demais casos.
function Provedor-Ia {
    $p = (Config-Ia 'IA_PROVEDOR').ToLower()
    if ($p) { return $p }
    if (Config-Ia 'IA_BASE_URL') { return 'personalizado' }
    if ((Config-Ia 'IA_API_KEY') -or (Config-Ia 'GROQ_API_KEY') -or (Config-Ia 'OPENAI_API_KEY')) { return 'groq' }
    return 'ollama'
}

function Url-Ollama { # endereço do Ollama, sem barra nem /v1 no final
    $u = Config-Ia 'IA_BASE_URL'
    if (-not $u) { $u = 'http://localhost:11434' }
    $u = $u.TrimEnd('/')
    if ($u.EndsWith('/v1')) { $u = $u.Substring(0, $u.Length - 3) }
    return $u.TrimEnd('/')
}

function Modelo-Ollama {
    $m = Config-Ia 'IA_MODELO'
    if ($m) { return $m } else { return $ModeloOllamaPadrao }
}

# Modelos baixados no Ollama, ou $null se ele não responder
function Modelos-Ollama {
    try {
        $r = Invoke-RestMethod -Uri "$(Url-Ollama)/api/tags" -UseBasicParsing -TimeoutSec 3
        return @($r.models | ForEach-Object { $_.name })
    } catch { return $null }
}

function Ollama-Respondendo { return ($null -ne (Modelos-Ollama)) }

function Modelo-Baixado([string]$Modelo) {
    if ($Modelo -notmatch ':') { $Modelo += ':latest' }
    return (@(Modelos-Ollama) -contains $Modelo)
}

# Caminho do ollama.exe (o instalador do Ollama põe no PATH, mas só para as próximas janelas)
function Encontrar-Ollama {
    $c = Get-Command ollama -ErrorAction SilentlyContinue
    if ($c) { return $c.Source }
    foreach ($p in @("$env:LOCALAPPDATA\Programs\Ollama\ollama.exe", "$env:ProgramFiles\Ollama\ollama.exe")) {
        if ($p -and (Test-Path $p)) { return $p }
    }
    return $null
}

# Abre "ollama serve" escondido e espera responder (até 30 s). Devolve o processo, ou $null.
function Iniciar-Ollama([string]$Ollama) {
    New-Item -ItemType Directory -Path $Ferramentas -Force | Out-Null
    try {
        $p = Start-Process -FilePath $Ollama -ArgumentList 'serve' -WindowStyle Hidden -PassThru `
            -RedirectStandardOutput (Join-Path $Ferramentas 'ollama.log') -RedirectStandardError (Join-Path $Ferramentas 'ollama-erros.log')
    } catch { return $null }
    for ($i = 0; $i -lt 60; $i++) {
        if (Ollama-Respondendo) { return $p }
        if ($p.HasExited) { return $null }
        Start-Sleep -Milliseconds 500
    }
    Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
    return $null
}

# Grava ou substitui a linha NOME=valor no .env, mantendo as demais (UTF-8 sem BOM)
function Definir-Env([string]$Nome, [string]$Valor) {
    $linhas = @()
    if (Test-Path $ArqEnv) { $linhas = @([IO.File]::ReadAllLines($ArqEnv)) }
    else { $linhas = @('# Configuração local do Code Analyzer (não versionada). Veja o README para as opções.') }
    $linhas = @($linhas | Where-Object { $_ -notmatch "^\s*$([regex]::Escape($Nome))\s*=" }) + "$Nome=$Valor"
    [IO.File]::WriteAllLines($ArqEnv, [string[]]$linhas)
}

function Remover-Env([string]$Nome) {
    if (-not (Test-Path $ArqEnv)) { return }
    $linhas = @([IO.File]::ReadAllLines($ArqEnv) | Where-Object { $_ -notmatch "^\s*$([regex]::Escape($Nome))\s*=" })
    [IO.File]::WriteAllLines($ArqEnv, [string[]]$linhas)
}
