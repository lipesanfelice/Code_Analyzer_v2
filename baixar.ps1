# =============================================================================
#  Code Analyzer - baixa, instala e abre o programa com um unico comando
#  (Windows). Cole no PowerShell (menu Iniciar > "PowerShell"):
#
#    irm https://raw.githubusercontent.com/lipesanfelice/Code_Analyzer_v2/main/baixar.ps1 | iex
#
#  O programa fica em %USERPROFILE%\CodeAnalyzer (para outra pasta, defina
#  $env:CODE_ANALYZER_DIR antes). Rodar o comando de novo atualiza o programa,
#  mantendo as configuracoes (.env) e as ferramentas ja instaladas (.ferramentas).
#  Depois da primeira vez, abra pelo atalho "Code Analyzer" na Area de Trabalho.
#
#  (Arquivo so com caracteres ASCII: e executado pelo "| iex", sem passar pelo
#  leitor de arquivos do PowerShell.)
# =============================================================================
& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'   # a barra de progresso deixa o download muito lento
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

    $repositorio = 'lipesanfelice/Code_Analyzer_v2'
    $pronta = "https://github.com/$repositorio/releases/latest/download/code-analyzer.zip"
    $fonte = "https://github.com/$repositorio/archive/refs/heads/main.zip"
    $destino = if ($env:CODE_ANALYZER_DIR) { $env:CODE_ANALYZER_DIR } else { Join-Path $HOME 'CodeAnalyzer' }

    function Titulo([string]$Texto) { Write-Host ''; Write-Host "==> $Texto" -ForegroundColor Cyan }
    function Erro([string]$Texto) { Write-Host "  [x]  $Texto" -ForegroundColor Red }

    # Nao mistura o programa com uma pasta que ja tem outras coisas
    if ((Test-Path $destino) -and -not (Test-Path (Join-Path $destino 'iniciar.bat')) -and
        (Get-ChildItem -Force $destino | Select-Object -First 1)) {
        Erro "A pasta $destino ja existe e nao e do Code Analyzer."
        Erro 'Escolha outra: $env:CODE_ANALYZER_DIR = "C:\outra-pasta" e rode o comando de novo.'
        return
    }

    $tmp = Join-Path ([IO.Path]::GetTempPath()) ('code-analyzer-' + [guid]::NewGuid())
    New-Item -ItemType Directory -Path $tmp | Out-Null
    try {
        Titulo 'Baixando o Code Analyzer'
        $zip = Join-Path $tmp 'pacote.zip'
        try {
            Invoke-WebRequest -Uri $pronta -OutFile $zip -UseBasicParsing
            Write-Host '  versao pronta mais recente (ja compilada)'
        } catch {
            Write-Host '  nenhuma versao pronta publicada; baixando o codigo-fonte (sera compilado na instalacao)'
            try {
                Invoke-WebRequest -Uri $fonte -OutFile $zip -UseBasicParsing
            } catch {
                Erro "Nao foi possivel baixar o Code Analyzer: $($_.Exception.Message)"
                Erro 'Verifique a conexao com a internet e tente de novo.'
                return
            }
        }
        $pasta = Join-Path $tmp 'x'
        Expand-Archive -Path $zip -DestinationPath $pasta
        $itens = @(Get-ChildItem -Force $pasta)
        $origem = if ($itens.Count -eq 1 -and $itens[0].PSIsContainer) { $itens[0].FullName } else { $pasta }

        Titulo "Copiando para $destino"
        New-Item -ItemType Directory -Path $destino -Force | Out-Null
        # Troca as pastas do programa inteiras (sem deixar arquivos de versoes antigas);
        # .env e .ferramentas nao vem no pacote e sao mantidos.
        foreach ($p in 'app', 'scripts', 'gradle') {
            $alvo = Join-Path $destino $p
            if (Test-Path $alvo) { Remove-Item -Recurse -Force $alvo }
        }
        foreach ($arquivo in Get-ChildItem -Recurse -Force -File $origem) {
            $relativo = $arquivo.FullName.Substring($origem.Length).TrimStart('\', '/')
            $alvo = Join-Path $destino $relativo
            New-Item -ItemType Directory -Path (Split-Path -Parent $alvo) -Force | Out-Null
            Copy-Item -LiteralPath $arquivo.FullName -Destination $alvo -Force
        }
        Write-Host '  pronto'
    } finally {
        Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
    }

    # Instala o que faltar (ferramentas, IA, atalho) e abre o programa
    $powershell = (Get-Process -Id $PID).Path
    & $powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $destino 'scripts\instalar.ps1') -PeloIniciar
    if ($LASTEXITCODE -ne 0) {
        Erro 'A instalacao nao terminou. Corrija o problema indicado acima e rode o comando de novo.'
        return
    }
    & $powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $destino 'scripts\iniciar.ps1')
}
