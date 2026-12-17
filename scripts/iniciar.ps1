# =============================================================================
#  Code Analyzer — inicializador para Windows (chamado por iniciar.bat)
#
#  Na primeira execução, roda o instalador para instalar o que faltar.
#  Coloca no PATH as ferramentas instaladas pelo instalar.bat (JDK, Python com
#  pytest/coverage, Node.js e Go), confere o que está disponível, abre o Ollama
#  (a IA local) se ele ainda não estiver rodando, recompila o programa se o
#  código mudou, inicia o servidor e abre o navegador.
#  Para encerrar, feche esta janela ou pressione Ctrl+C.
#
#  Opções:  -Porta N         porta HTTP (padrão: PORT do .env ou do ambiente, ou 8080)
#           -SemNavegador    não abre o navegador
# =============================================================================
param(
    [int]$Porta = 0,
    [switch]$SemNavegador
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\ambiente.ps1"

Carregar-Ambiente
if ($Porta -le 0) { $Porta = if (Config-Ia 'PORT') { [int](Config-Ia 'PORT') } else { 8080 } }   # PORT do ambiente ou do .env

# ----------------------------------------------------------------- primeira execução
if (-not (Test-Path $MarcaInstalado) -or (Versao-Java) -lt $JavaMinimo -or (-not (Test-Path $Jar) -and -not (Tem-Codigo-Fonte))) {
    Escrever-Titulo "Primeira execução: instalando o que o Code Analyzer precisa"
    $powershell = (Get-Process -Id $PID).Path
    & $powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'instalar.ps1') -PeloIniciar
    if ($LASTEXITCODE -ne 0) {
        Escrever-Erro "A instalação não terminou. Corrija o problema indicado acima e abra o programa de novo."
        exit 1
    }
    Carregar-Ambiente
}

# ----------------------------------------------------------------- ferramentas
Escrever-Titulo "Ferramentas"
$v = Versao-Java
if ($v -lt $JavaMinimo) {
    Escrever-Erro "JDK $JavaMinimo não encontrado. Execute instalar.bat primeiro."
    exit 1
}
Escrever-Ok "Java $v (testes Java)"
if (Python-Com-Pytest) { Escrever-Ok "Python + pytest + coverage (testes Python)" }
else { Escrever-Aviso "Python com pytest não encontrado: os testes Python não serão executados." }
$v = Versao-Node
if ($v -ge $NodeMinimo) { Escrever-Ok "Node.js $v (testes JavaScript)" }
elseif ($v -ge 18) { Escrever-Aviso "Node.js ${v}: os testes JavaScript rodam, mas sem cobertura (requer o $NodeMinimo)." }
else { Escrever-Aviso "Node.js $NodeMinimo não encontrado: os testes JavaScript não serão executados." }
if ((Versao-Go) -ge $GoMinimo) { Escrever-Ok "$((Executar 'go' @('env', 'GOVERSION')).Texto) (testes Go)" }
else { Escrever-Aviso "Go não encontrado: os testes Go não serão executados." }

# ----------------------------------------------------------------- IA
$ollamaIniciado = $null   # o "ollama serve" aberto por este script, fechado ao sair
$provedor = Provedor-Ia
Escrever-Titulo "IA ($provedor)"
if ($provedor -eq 'ollama') {
    $modelo = Modelo-Ollama
    $exeOllama = Encontrar-Ollama
    if (Ollama-Respondendo) {
        Escrever-Ok "Ollama rodando em $(Url-Ollama)"
    } elseif (-not $exeOllama) {
        Escrever-Aviso "Ollama não instalado: o programa abre, mas não gera testes. Rode instalar.bat (ou veja https://ollama.com)."
    } else {
        $ollamaIniciado = Iniciar-Ollama $exeOllama
        if ($ollamaIniciado) { Escrever-Ok "Ollama iniciado em $(Url-Ollama) (será fechado junto com o Code Analyzer)" }
        else { Escrever-Aviso "Não foi possível abrir o Ollama (veja .ferramentas\ollama-erros.log); abra o aplicativo Ollama pelo menu Iniciar." }
    }
    if (Ollama-Respondendo) {
        if (Modelo-Baixado $modelo) { Escrever-Ok "Modelo $modelo" }
        else { Escrever-Aviso "O modelo $modelo não está baixado. Baixe-o com: ollama pull $modelo" }
    }
} elseif ($provedor -ne 'personalizado' -and -not ((Config-Ia 'IA_API_KEY') -or (Config-Ia 'GROQ_API_KEY') -or (Config-Ia 'OPENAI_API_KEY'))) {
    Escrever-Aviso "Chave da API da IA não configurada: defina IA_API_KEY no arquivo .env (ou use o Ollama: instalar.bat -Ollama)."
} else {
    Escrever-Ok "Usando o provedor $provedor (configurado no .env ou nas variáveis de ambiente)"
}
function Parar-Ollama {
    if ($ollamaIniciado -and -not $ollamaIniciado.HasExited) {
        Stop-Process -Id $ollamaIniciado.Id -Force -ErrorAction SilentlyContinue
    }
}

try {
    # ----------------------------------------------------------------- compilação
    $precisaCompilar = (Tem-Codigo-Fonte) -and -not (Test-Path $Jar)
    if ((Tem-Codigo-Fonte) -and -not $precisaCompilar) {
        $dataJar = (Get-Item $Jar).LastWriteTime
        $fontes = @(Get-ChildItem -Recurse -File (Join-Path $Raiz 'app\src')) +
            @(Get-Item (Join-Path $Raiz 'app\build.gradle'), (Join-Path $Raiz 'gradle\libs.versions.toml'))
        $precisaCompilar = [bool]($fontes | Where-Object { $_.LastWriteTime -gt $dataJar } | Select-Object -First 1)
    }
    if ($precisaCompilar) {
        Escrever-Titulo "Compilando o Code Analyzer (o código mudou desde a última compilação)"
        if (-not (Compilar)) { Escrever-Erro "A compilação falhou (veja as mensagens acima)."; exit 1 }
        Escrever-Ok "Programa gerado em app\build\libs\code-analyzer.jar"
    }

    # ----------------------------------------------------------------- servidor
    function Porta-Ocupada([int]$P) {
        $cliente = New-Object Net.Sockets.TcpClient
        try {
            $tentativa = $cliente.BeginConnect('127.0.0.1', $P, $null, $null)
            return ($tentativa.AsyncWaitHandle.WaitOne(300) -and $cliente.Connected)
        } catch { return $false } finally { $cliente.Close() }
    }

    function Abrir-Navegador([string]$Url) {
        if (-not $SemNavegador) { Start-Process $Url }
    }

    if (Porta-Ocupada $Porta) {
        $nossa = $false
        try { $nossa = [bool](Invoke-RestMethod -Uri "http://localhost:$Porta/api/info" -UseBasicParsing -TimeoutSec 3).versao } catch { }
        if ($nossa) {
            Escrever-Ok "O Code Analyzer já está rodando em http://localhost:$Porta"
            Abrir-Navegador "http://localhost:$Porta/"
            exit 0
        }
        $original = $Porta
        foreach ($p in ($Porta + 1)..($Porta + 20)) {
            if (-not (Porta-Ocupada $p)) { $Porta = $p; break }
        }
        if ($Porta -eq $original) { Escrever-Erro "A porta $original está ocupada. Use -Porta para escolher outra."; exit 1 }
        Escrever-Aviso "A porta $original está ocupada; usando a porta $Porta."
    }

    Escrever-Titulo "Iniciando o servidor em http://localhost:$Porta"
    $env:PORT = "$Porta"
    $java = if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
    $servidor = Start-Process -FilePath $java -ArgumentList '-jar', ('"' + $Jar + '"') -WorkingDirectory $Raiz -NoNewWindow -PassThru
    try {
        $pronto = $false
        for ($i = 0; $i -lt 180 -and -not $pronto; $i++) {
            if ($servidor.HasExited) { Escrever-Erro "O servidor terminou durante a inicialização (veja as mensagens acima)."; exit 1 }
            $pronto = Porta-Ocupada $Porta
            if (-not $pronto) { Start-Sleep -Seconds 1 }
        }
        if (-not $pronto) { Escrever-Erro "O servidor não respondeu a tempo."; exit 1 }
        Write-Host ""
        Escrever-Ok "Code Analyzer pronto em http://localhost:$Porta  —  feche esta janela ou pressione Ctrl+C para encerrar."
        Write-Host ""
        Abrir-Navegador "http://localhost:$Porta/"
        $servidor.WaitForExit()
    } finally {
        if (-not $servidor.HasExited) {
            Write-Host "Encerrando o Code Analyzer…"
            Stop-Process -Id $servidor.Id -Force -ErrorAction SilentlyContinue
        }
    }
} finally {
    Parar-Ollama
}
