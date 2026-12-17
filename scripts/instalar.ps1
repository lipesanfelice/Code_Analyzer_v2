# =============================================================================
#  Code Analyzer — instalador para Windows (chamado por instalar.bat)
#
#  Instala tudo o que o programa precisa para gerar E executar os testes:
#    • JDK 21 (Eclipse Temurin)  — servidor e testes Java (JUnit 5 + JaCoCo)
#    • Python 3 + pytest + coverage.py — testes Python
#    • Node.js 22                — testes JavaScript (node:test + cobertura)
#    • Go                        — testes Go (go test + cobertura)
#    • Ollama + modelo de código — a IA, rodando localmente (grátis, sem chave)
#  e compila o programa (app\build\libs\code-analyzer.jar).
#
#  O que já estiver instalado na versão certa é reaproveitado. JDK, Node.js e Go
#  são baixados para a pasta .ferramentas\ do projeto (sem precisar de
#  administrador). O Python e o Ollama, se faltarem, são instalados para o
#  usuário atual.
#
#  Opções:  -Sim           não faz perguntas (responde "sim" a tudo)
#           -Ollama        passa a usar o Ollama mesmo que o .env tenha outro provedor
#           -SemIa         não configura a IA (Ollama ou chave de API)
#           -SemCompilar   não compila o programa
#           -SemAtalho     não cria o atalho "Code Analyzer" (Área de Trabalho e menu Iniciar)
# =============================================================================
param(
    [switch]$Sim,
    [switch]$Ollama,
    [Alias('SemChave')][switch]$SemIa,
    [switch]$SemCompilar,
    [switch]$SemAtalho,
    [switch]$PeloIniciar   # uso interno: chamado pelo iniciar.ps1 na primeira execução
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot\ambiente.ps1"

function Confirmar([string]$Pergunta) {
    if ($Sim) { return $true }
    $r = Read-Host "  $Pergunta [S/n]"
    return -not ($r -match '^[nN]')
}

# ----------------------------------------------------------------- plataforma
$arqSistema = if ($env:PROCESSOR_ARCHITEW6432) { $env:PROCESSOR_ARCHITEW6432 } else { $env:PROCESSOR_ARCHITECTURE }
switch ($arqSistema) {
    'AMD64' { $ArqJdk = 'x64'; $ArqNode = 'x64'; $ArqGo = 'amd64'; $ArqPython = 'amd64' }
    'ARM64' { $ArqJdk = 'aarch64'; $ArqNode = 'arm64'; $ArqGo = 'arm64'; $ArqPython = 'arm64' }
    default { Escrever-Erro "Arquitetura não suportada: $arqSistema"; exit 1 }
}

function Baixar([string]$Url, [string]$Destino) {
    Write-Host "    baixando $Url"
    Invoke-WebRequest -Uri $Url -OutFile $Destino -UseBasicParsing
}

# Baixa um .zip, confere o SHA-256 e extrai o conteúdo da pasta principal para $Destino.
function Baixar-E-Extrair([string]$Url, [string]$Sha256, [string]$Destino) {
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("code-analyzer-" + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $tmp | Out-Null
    try {
        $zip = Join-Path $tmp 'pacote.zip'
        Baixar $Url $zip
        $obtido = (Get-FileHash -Algorithm SHA256 -Path $zip).Hash
        if (-not $Sha256 -or $obtido -ne $Sha256) {
            throw "Checksum SHA-256 não confere para $Url (esperado: $Sha256, obtido: $obtido)"
        }
        $pasta = Join-Path $tmp 'x'
        New-Item -ItemType Directory -Path $pasta | Out-Null
        Write-Host "    extraindo…"
        $tar = Join-Path $env:SystemRoot 'System32\tar.exe'
        $extraiu = $false
        if (Test-Path $tar) {
            & $tar -xf $zip -C $pasta
            $extraiu = ($LASTEXITCODE -eq 0)
        }
        if (-not $extraiu) {
            Remove-Item -Recurse -Force $pasta; New-Item -ItemType Directory -Path $pasta | Out-Null
            Expand-Archive -Path $zip -DestinationPath $pasta
        }
        $itens = @(Get-ChildItem $pasta)
        $raizPacote = if ($itens.Count -eq 1 -and $itens[0].PSIsContainer) { $itens[0].FullName } else { $pasta }
        if (Test-Path $Destino) { Remove-Item -Recurse -Force $Destino }
        New-Item -ItemType Directory -Path (Split-Path -Parent $Destino) -Force | Out-Null
        Move-Item -Path $raizPacote -Destination $Destino
    } finally {
        Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
    }
}

Carregar-Ambiente

# ----------------------------------------------------------------- Java
Escrever-Titulo "Java (JDK $JavaMinimo)"
$v = Versao-Java
if ($v -ge $JavaMinimo) {
    Escrever-Ok "JDK $v encontrado em $env:JAVA_HOME"
} else {
    if ($v -gt 0) { Escrever-Aviso "JDK $v encontrado, mas é necessário o $JavaMinimo ou superior." }
    else { Escrever-Aviso "JDK não encontrado (é preciso o JDK completo, com o compilador javac)." }
    if (-not (Confirmar "Baixar o Eclipse Temurin $JavaMinimo para .ferramentas\jdk?")) {
        Escrever-Erro "Sem o JDK $JavaMinimo o Code Analyzer não funciona."; exit 1
    }
    try {
        $api = "https://api.adoptium.net/v3/assets/latest/$JavaMinimo/hotspot?architecture=$ArqJdk&image_type=jdk&os=windows&vendor=eclipse"
        $pacote = (Invoke-RestMethod -Uri $api -UseBasicParsing | ForEach-Object { $_ } | Select-Object -First 1).binary.package
        Baixar-E-Extrair $pacote.link $pacote.checksum (Join-Path $Ferramentas 'jdk')
    } catch {
        Escrever-Erro "Não foi possível baixar o JDK: $($_.Exception.Message)"
        Escrever-Erro "Verifique a conexão ou instale o JDK $JavaMinimo manualmente (https://adoptium.net)."
        exit 1
    }
    $env:JAVA_HOME = $null
    Carregar-Ambiente
    Escrever-Ok "JDK $(Versao-Java) instalado em $env:JAVA_HOME"
}

# ----------------------------------------------------------------- Python
Escrever-Titulo "Python 3 + pytest + coverage.py"
$py = Encontrar-Python
if (-not $py) {
    Escrever-Aviso "Python 3.$PythonMinimo ou superior não encontrado."
    if (Confirmar "Instalar o Python 3.12 para o usuário atual?") {
        $instalou = $false
        if (Existe-Comando 'winget') {
            & winget install --exact --id Python.Python.3.12 --scope user --silent --accept-package-agreements --accept-source-agreements
            $instalou = ($LASTEXITCODE -eq 0)
        }
        if (-not $instalou) {
            # Sem winget: instalador oficial do python.org, para o usuário atual e sem janelas
            $versaoPy = '3.12.10'
            $instalador = Join-Path ([IO.Path]::GetTempPath()) "python-$versaoPy-$ArqPython.exe"
            try {
                Baixar "https://www.python.org/ftp/python/$versaoPy/python-$versaoPy-$ArqPython.exe" $instalador
                $assinatura = Get-AuthenticodeSignature $instalador
                if ($assinatura.Status -ne 'Valid' -or $assinatura.SignerCertificate.Subject -notmatch 'Python Software Foundation') {
                    throw "assinatura digital inválida no instalador do Python"
                }
                $p = Start-Process -FilePath $instalador -ArgumentList '/quiet', 'InstallAllUsers=0', 'PrependPath=1', 'Include_test=0' -Wait -PassThru
                $instalou = ($p.ExitCode -eq 0)
            } catch {
                Escrever-Erro "Falha ao instalar o Python: $($_.Exception.Message)"
            } finally {
                Remove-Item $instalador -ErrorAction SilentlyContinue
            }
        }
        $py = Encontrar-Python
    }
    if (-not $py) { Escrever-Aviso "Sem Python os testes Python não serão executados (instale-o em https://www.python.org)." }
}
if ($py) {
    Escrever-Ok "$((Executar $py @('--version')).Texto) em $py"
    $pyVenv = Join-Path $Venv 'Scripts\python.exe'
    if ((Test-Path $pyVenv) -and (Executar $pyVenv @('-c', 'import pytest, coverage')).Codigo -eq 0) {
        Escrever-Ok "pytest e coverage.py já instalados em .ferramentas\python"
    } else {
        # Ambiente virtual próprio: não mexe nos pacotes do Python do sistema
        if (Test-Path $Venv) { Remove-Item -Recurse -Force $Venv }
        & $py -m venv $Venv
        if ($LASTEXITCODE -ne 0) { Escrever-Erro "Não foi possível criar o ambiente virtual Python."; exit 1 }
        & $pyVenv -m pip install --disable-pip-version-check --quiet --upgrade pytest coverage
        if ($LASTEXITCODE -ne 0) { Escrever-Erro "Falha ao instalar pytest e coverage."; exit 1 }
        $vp = (Executar $pyVenv @('-c', 'import pytest, coverage; print(pytest.__version__, coverage.__version__)')).Texto -split ' '
        Escrever-Ok "pytest $($vp[0]) e coverage $($vp[1]) instalados em .ferramentas\python"
    }
    Carregar-Ambiente
}

# ----------------------------------------------------------------- Node.js
Escrever-Titulo "Node.js $NodeMinimo"
$v = Versao-Node
if ($v -ge $NodeMinimo) {
    Escrever-Ok "Node.js $((Executar 'node' @('--version')).Texto) em $((Get-Command node).Source)"
} else {
    if ($v -gt 0) { Escrever-Aviso "Node.js $v encontrado; a cobertura de JavaScript exige o $NodeMinimo ou superior." }
    else { Escrever-Aviso "Node.js não encontrado." }
    if (Confirmar "Baixar o Node.js $NodeMinimo para .ferramentas\node?") {
        try {
            $base = "https://nodejs.org/dist/latest-v$NodeMinimo.x"
            $somas = (Invoke-WebRequest -Uri "$base/SHASUMS256.txt" -UseBasicParsing).Content
            $m = [regex]::Match($somas, "(?m)^([0-9a-f]{64})\s+(node-v[\d.]+-win-$ArqNode\.zip)\s*$")
            if (-not $m.Success) { throw "versão para win-$ArqNode não encontrada em $base" }
            Baixar-E-Extrair "$base/$($m.Groups[2].Value)" $m.Groups[1].Value (Join-Path $Ferramentas 'node')
            Carregar-Ambiente
            Escrever-Ok "Node.js $((Executar 'node' @('--version')).Texto) instalado em .ferramentas\node"
        } catch {
            Escrever-Aviso "Node.js não instalado ($($_.Exception.Message)): os testes JavaScript não serão executados."
        }
    }
}

# ----------------------------------------------------------------- Go
Escrever-Titulo "Go"
$v = Versao-Go
if ($v -ge $GoMinimo) {
    Escrever-Ok "$((Executar 'go' @('version')).Texto)"
} else {
    if ($v -gt 0) { Escrever-Aviso "Go 1.$v encontrado; é necessário o 1.$GoMinimo ou superior." }
    else { Escrever-Aviso "Go não encontrado." }
    if (Confirmar "Baixar a versão estável do Go para .ferramentas\go?") {
        try {
            $versoes = Invoke-RestMethod -Uri 'https://go.dev/dl/?mode=json' -UseBasicParsing
            $estavel = @($versoes | Where-Object { $_.stable })[0]
            $arquivo = @($estavel.files | Where-Object { $_.os -eq 'windows' -and $_.arch -eq $ArqGo -and $_.kind -eq 'archive' })[0]
            if (-not $arquivo) { throw "pacote windows-$ArqGo não encontrado" }
            Baixar-E-Extrair "https://dl.google.com/go/$($arquivo.filename)" $arquivo.sha256 (Join-Path $Ferramentas 'go')
            Carregar-Ambiente
            Escrever-Ok "$((Executar 'go' @('version')).Texto) instalado em .ferramentas\go"
        } catch {
            Escrever-Aviso "Go não instalado ($($_.Exception.Message)): os testes Go não serão executados."
        }
    }
}

# ----------------------------------------------------------------- compilação
if (-not $SemCompilar) {
    if (Tem-Codigo-Fonte) {
        Escrever-Titulo "Compilando o Code Analyzer"
        if (-not (Compilar)) { Escrever-Erro "A compilação falhou (veja as mensagens acima)."; exit 1 }
        Escrever-Ok "Programa gerado em app\build\libs\code-analyzer.jar"
    } elseif (Test-Path $Jar) {
        Escrever-Titulo "Code Analyzer"
        Escrever-Ok "Programa já compilado (versão pronta)."
    } else {
        Escrever-Erro "Pacote incompleto: não há o programa (app\build\libs\code-analyzer.jar) nem o código-fonte."
        Escrever-Erro "Baixe o Code Analyzer novamente (veja o README)."
        exit 1
    }
}

# ----------------------------------------------------------------- IA (Ollama)
function Instalar-Ollama {
    if (Existe-Comando 'winget') {
        & winget install --exact --id Ollama.Ollama --silent --accept-package-agreements --accept-source-agreements
        if ($LASTEXITCODE -eq 0 -and (Encontrar-Ollama)) { return $true }
    }
    # Sem winget: instalador oficial do site do Ollama
    $instalador = Join-Path ([IO.Path]::GetTempPath()) 'OllamaSetup.exe'
    try {
        Baixar 'https://ollama.com/download/OllamaSetup.exe' $instalador
        $assinatura = Get-AuthenticodeSignature $instalador
        if ($assinatura.Status -ne 'Valid' -or $assinatura.SignerCertificate.Subject -notmatch 'Ollama') {
            throw "assinatura digital inválida no instalador do Ollama"
        }
        $p = Start-Process -FilePath $instalador -ArgumentList '/VERYSILENT', '/NORESTART', '/SUPPRESSMSGBOXES' -Wait -PassThru
        return ($p.ExitCode -eq 0 -and (Encontrar-Ollama))
    } catch {
        Escrever-Erro "Falha ao instalar o Ollama: $($_.Exception.Message)"
        return $false
    } finally {
        Remove-Item $instalador -ErrorAction SilentlyContinue
    }
}

function Tamanho-Modelo([string]$Modelo) {
    if ($Modelo -match ':3b$') { return 'cerca de 1,9 GB' }
    if ($Modelo -match ':7b$') { return 'cerca de 4,7 GB' }
    if ($Modelo -match ':14b$') { return 'cerca de 9 GB' }
    return 'alguns GB'
}

# Alternativa em nuvem, oferecida quando o usuário não quer (ou não consegue) usar o Ollama
function Pedir-Chave-Groq {
    if ($Sim) { return $false }
    Write-Host "  Alternativa: a API da Groq (gratuita, na nuvem). Crie uma chave em https://console.groq.com/keys"
    Write-Host "  e cole abaixo, ou deixe em branco para configurar depois."
    $segura = Read-Host "  Chave da API da Groq" -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($segura)
    try { $chave = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
    if (-not $chave) { return $false }
    Definir-Env 'IA_PROVEDOR' 'groq'
    Definir-Env 'IA_API_KEY' $chave.Trim()
    Remover-Env 'IA_MODELO'      # o modelo e o endereço do Ollama não valem para a Groq
    Remover-Env 'IA_BASE_URL'
    Escrever-Ok "Groq configurada: chave salva em .env"
    return $true
}

function Sem-Ia {
    if (Pedir-Chave-Groq) { return }
    Escrever-Aviso "Sem IA: o programa abre, mas só gera testes depois que o Ollama estiver instalado"
    Escrever-Aviso "(rode instalar.bat de novo) ou que uma chave de API for configurada no .env."
}

function Configurar-Ia {
    Escrever-Titulo "IA"
    $provedor = Provedor-Ia
    if ($Ollama -and $provedor -ne 'ollama') {
        Definir-Env 'IA_PROVEDOR' 'ollama'
        Remover-Env 'IA_MODELO'      # eram do provedor anterior
        Remover-Env 'IA_BASE_URL'
        $provedor = Provedor-Ia
        if ($provedor -ne 'ollama') { Escrever-Aviso "A variável de ambiente IA_PROVEDOR=$provedor tem prioridade sobre o .env." }
    }
    if ($provedor -ne 'ollama') {
        Escrever-Ok "IA configurada: $provedor. Para usar a IA local (Ollama), rode: instalar.bat -Ollama"
        return
    }

    Write-Host "  A IA roda no seu computador com o Ollama: gratuita, sem chave de API e sem enviar o código para fora."
    $exe = Encontrar-Ollama
    if (-not $exe -and -not (Ollama-Respondendo)) {
        Escrever-Aviso "Ollama não encontrado."
        if ((Confirmar "Instalar o Ollama (https://ollama.com)?") -and (Instalar-Ollama)) {
            $exe = Encontrar-Ollama
            Escrever-Ok "Ollama instalado."
        } else {
            Escrever-Aviso "Ollama não instalado."
            Sem-Ia
            return
        }
    }

    $temporario = $null
    try {
        if (-not (Ollama-Respondendo)) {
            # O aplicativo do Ollama costuma abrir sozinho após a instalação; espera um pouco por ele
            for ($i = 0; $i -lt 10 -and -not (Ollama-Respondendo); $i++) { Start-Sleep -Seconds 1 }
        }
        if (-not (Ollama-Respondendo)) {
            $temporario = Iniciar-Ollama $exe
            if (-not $temporario) {
                Escrever-Erro "O Ollama não respondeu em $(Url-Ollama) (veja .ferramentas\ollama-erros.log)."
                Sem-Ia
                return
            }
            Escrever-Ok "Servidor do Ollama aberto temporariamente para baixar o modelo."
        }
        Escrever-Ok "Ollama respondendo em $(Url-Ollama)"

        $modelo = Config-Ia 'IA_MODELO'
        if (-not $modelo) {
            $memoria = [math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB)
            if ($memoria -ge 24) { $modelo = 'qwen2.5-coder:14b' }
            elseif ($memoria -ge 8) { $modelo = 'qwen2.5-coder:7b' }
            else { $modelo = 'qwen2.5-coder:3b' }
            Write-Host "  Memória RAM: $memoria GB -> modelo escolhido: $modelo (dá para trocar em IA_MODELO no .env)"
        }

        if (Modelo-Baixado $modelo) {
            Escrever-Ok "Modelo $modelo já baixado."
        } elseif (-not $exe) {
            Escrever-Aviso "Baixe o modelo no computador do Ollama com: ollama pull $modelo"
        } elseif (Confirmar "Baixar o modelo $modelo ($(Tamanho-Modelo $modelo); só na primeira vez)?") {
            $env:OLLAMA_HOST = Url-Ollama
            & $exe pull $modelo
            if ($LASTEXITCODE -eq 0) { Escrever-Ok "Modelo $modelo baixado." }
            else { Escrever-Aviso "Não foi possível baixar o modelo agora. Tente depois com: ollama pull $modelo" }
        } else {
            Escrever-Aviso "Sem o modelo a IA não responde. Baixe-o depois com: ollama pull $modelo"
        }

        Definir-Env 'IA_PROVEDOR' 'ollama'
        Definir-Env 'IA_MODELO' $modelo
        Escrever-Ok "Configuração salva em .env (IA_PROVEDOR=ollama, IA_MODELO=$modelo)."
    } finally {
        if ($temporario -and -not $temporario.HasExited) {
            Stop-Process -Id $temporario.Id -Force -ErrorAction SilentlyContinue
        }
    }
}

if (-not $SemIa) { Configurar-Ia }

# ----------------------------------------------------------------- atalho
function Criar-Atalho {
    $shell = New-Object -ComObject WScript.Shell
    $criados = @()
    foreach ($pasta in @([Environment]::GetFolderPath('Desktop'), [Environment]::GetFolderPath('Programs'))) {
        if (-not $pasta -or -not (Test-Path $pasta)) { continue }
        $atalho = $shell.CreateShortcut((Join-Path $pasta 'Code Analyzer.lnk'))
        $atalho.TargetPath = Join-Path $Raiz 'iniciar.bat'
        $atalho.WorkingDirectory = $Raiz
        $atalho.Description = 'Gera, executa e explica testes unitários com IA'
        $atalho.Save()
        $criados += $pasta
    }
    if ($criados.Count -eq 0) { throw "pasta da Área de Trabalho não encontrada" }
}

if (-not $SemAtalho) {
    Escrever-Titulo "Atalho"
    try {
        Criar-Atalho
        Escrever-Ok "Atalho ""Code Analyzer"" criado na Área de Trabalho e no menu Iniciar."
    } catch {
        Escrever-Aviso "Não foi possível criar o atalho ($($_.Exception.Message)); abra o programa com iniciar.bat"
    }
}

# ----------------------------------------------------------------- resumo
Escrever-Titulo "Resumo"
$linhaJava = ((Executar 'javac' @('-version')).Texto -split "`r?`n" | Where-Object { $_ -match '^javac' } | Select-Object -First 1)
Write-Host ("  {0,-10} {1}" -f 'Java', $linhaJava)
if (Python-Com-Pytest) { $tPy = "$((Executar (Join-Path $Venv 'Scripts\python.exe') @('--version')).Texto) + pytest + coverage" }
else { $tPy = 'não instalado (testes Python não serão executados)' }
Write-Host ("  {0,-10} {1}" -f 'Python', $tPy)
if (Existe-Comando 'node') { $tNode = (Executar 'node' @('--version')).Texto } else { $tNode = 'não instalado (testes JavaScript não serão executados)' }
Write-Host ("  {0,-10} {1}" -f 'Node.js', $tNode)
if (Existe-Comando 'go') { $tGo = (Executar 'go' @('env', 'GOVERSION')).Texto } else { $tGo = 'não instalado (testes Go não serão executados)' }
Write-Host ("  {0,-10} {1}" -f 'Go', $tGo)
if ((Provedor-Ia) -eq 'ollama') {
    if (-not (Encontrar-Ollama) -and -not (Ollama-Respondendo)) { $tIa = 'Ollama não instalado (o programa não gera testes até configurar a IA)' }
    else { $tIa = "Ollama, modelo $(Modelo-Ollama)" }
} else { $tIa = Provedor-Ia }
Write-Host ("  {0,-10} {1}" -f 'IA', $tIa)
Write-Host ""
New-Item -ItemType Directory -Path $Ferramentas -Force | Out-Null
Set-Content -Path $MarcaInstalado -Value (Get-Date -Format 'yyyy-MM-dd HH:mm:ss')
if ($PeloIniciar) { Escrever-Ok "Instalação concluída. Abrindo o programa..." }
else { Escrever-Ok "Instalação concluída. Para abrir o programa, use o atalho ""Code Analyzer"" ou iniciar.bat" }
