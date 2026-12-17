#!/usr/bin/env bash
# =============================================================================
#  Code Analyzer — instalador para Linux e macOS
#
#  Instala tudo o que o programa precisa para gerar E executar os testes:
#    • JDK 21 (Eclipse Temurin)  — servidor e testes Java (JUnit 5 + JaCoCo)
#    • Python 3 + pytest + coverage.py — testes Python
#    • Node.js 22                — testes JavaScript (node:test + cobertura)
#    • Go                        — testes Go (go test + cobertura)
#    • Ollama + modelo de código — a IA, rodando localmente (grátis, sem chave)
#  e compila o programa (app/build/libs/code-analyzer.jar).
#
#  O que já estiver instalado na versão certa é reaproveitado. O que faltar é
#  baixado para a pasta .ferramentas/ do projeto (sem precisar de root). O Python
#  (se não existir) e o Ollama são instalados no sistema e podem pedir a senha.
#
#  Uso:  ./instalar.sh [opções]
#    -s, --sim           não faz perguntas (responde "sim" a tudo)
#        --ollama        passa a usar o Ollama mesmo que o .env tenha outro provedor
#        --sem-ia        não configura a IA (Ollama ou chave de API)
#        --sem-compilar  não compila o programa
#        --sem-atalho    não cria o atalho "Code Analyzer" (menu de aplicativos / Mesa)
#    -h, --ajuda         mostra esta ajuda
# =============================================================================
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/ambiente.sh
source "$RAIZ/scripts/ambiente.sh"

SIM=0
CONFIGURAR_IA=1
FORCAR_OLLAMA=0
COMPILAR=1
ATALHO=1
PELO_INICIAR=0
for arg in "$@"; do
  case "$arg" in
    --sem-atalho) ATALHO=0 ;;
    --pelo-iniciar) PELO_INICIAR=1 ;;   # uso interno: chamado pelo iniciar.sh na primeira execução
    -s|--sim) SIM=1 ;;
    --ollama) FORCAR_OLLAMA=1 ;;
    --sem-ia|--sem-chave) CONFIGURAR_IA=0 ;;
    --sem-compilar) COMPILAR=0 ;;
    -h|--ajuda) sed -n '2,24p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) erro "Opção desconhecida: $arg (use --ajuda)"; exit 2 ;;
  esac
done

confirmar() { # pergunta sim/não (padrão: sim)
  [ "$SIM" = 1 ] && return 0
  [ -t 0 ] || return 0
  local r
  read -r -p "  $1 [S/n] " r || true
  case "$r" in [nN]*) return 1 ;; *) return 0 ;; esac
}

# ----------------------------------------------------------------- plataforma
case "$(uname -s)" in
  Linux) SO=linux ;;
  Darwin) SO=mac ;;
  *) erro "Sistema não suportado por este script: $(uname -s). No Windows, use instalar.bat."; exit 1 ;;
esac
case "$(uname -m)" in
  x86_64|amd64) ARQ_JDK=x64; ARQ_NODE=x64; ARQ_GO=amd64 ;;
  aarch64|arm64) ARQ_JDK=aarch64; ARQ_NODE=arm64; ARQ_GO=arm64 ;;
  *) erro "Arquitetura não suportada: $(uname -m)"; exit 1 ;;
esac
if [ "$SO" = mac ]; then SO_NODE=darwin; SO_GO=darwin; else SO_NODE=linux; SO_GO=linux; fi

# instalar_pacotes <apt/dnf/zypper> <pacman> <brew>: usa o gerenciador de pacotes do sistema
instalar_pacotes() {
  local sudo=""
  if [ "$(id -u)" -ne 0 ]; then
    command -v sudo >/dev/null 2>&1 || { erro "É preciso ser administrador (sudo) para instalar: $1"; return 1; }
    sudo="sudo"
  fi
  if [ "$SO" = mac ]; then
    command -v brew >/dev/null 2>&1 || { erro "Instale o Homebrew (https://brew.sh) ou instale manualmente: $3"; return 1; }
    # shellcheck disable=SC2086
    brew install $3
  elif command -v apt-get >/dev/null 2>&1; then
    # shellcheck disable=SC2086
    $sudo apt-get update -qq && $sudo env DEBIAN_FRONTEND=noninteractive apt-get install -y -qq $1
  elif command -v dnf >/dev/null 2>&1; then
    # shellcheck disable=SC2086
    $sudo dnf install -y $1
  elif command -v pacman >/dev/null 2>&1; then
    # shellcheck disable=SC2086
    $sudo pacman -S --needed --noconfirm $2
  elif command -v zypper >/dev/null 2>&1; then
    # shellcheck disable=SC2086
    $sudo zypper install -y $1
  else
    erro "Gerenciador de pacotes não reconhecido: instale manualmente $1"; return 1
  fi
}

FALTANDO=""
for c in curl tar; do
  command -v "$c" >/dev/null 2>&1 || FALTANDO="$FALTANDO $c"
done
if [ -n "$FALTANDO" ]; then
  titulo "Utilitários do sistema"
  aviso "Faltam os comandos:$FALTANDO"
  if confirmar "Instalá-los pelo gerenciador de pacotes (pode pedir a senha)?"; then
    instalar_pacotes "curl ca-certificates tar" "curl tar" "curl" || exit 1
  else
    erro "Instale$FALTANDO e rode o instalador novamente."; exit 1
  fi
fi

sha256() {
  if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1
  else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

# baixar_e_extrair <url> <sha256 esperado> <pasta destino>
# Corpo entre parênteses: roda em um subshell, e o trap apaga a pasta temporária ao sair.
# Cada passo é verificado explicitamente (o set -e não vale dentro de "funcao || ...").
baixar_e_extrair() (
  url="$1"; esperado="$2"; destino="$3"
  tmp="$(mktemp -d)" || exit 1
  trap 'rm -rf "$tmp"' EXIT
  echo "    baixando $url"
  curl -fL --retry 3 --progress-bar -o "$tmp/pacote.tar.gz" "$url" || { erro "Falha no download de $url"; exit 1; }
  obtido="$(sha256 "$tmp/pacote.tar.gz")"
  if [ -z "$esperado" ] || [ "$obtido" != "$esperado" ]; then
    erro "Checksum SHA-256 não confere para $url"
    erro "  esperado: ${esperado:-(não obtido)}"
    erro "  obtido:   $obtido"
    exit 1
  fi
  mkdir -p "$tmp/x" "$(dirname "$destino")" || exit 1
  tar -xzf "$tmp/pacote.tar.gz" -C "$tmp/x" --strip-components=1 || { erro "Falha ao extrair $url"; exit 1; }
  rm -rf "$destino" && mv "$tmp/x" "$destino"
)

carregar_ambiente

# ----------------------------------------------------------------- Java
instalar_jdk() {
  local api="https://api.adoptium.net/v3/binary/latest/$JAVA_MINIMO/ga/$SO/$ARQ_JDK/jdk/hotspot/normal/eclipse"
  local url soma
  # A API redireciona para o arquivo publicado no GitHub, que tem um .sha256.txt ao lado
  url="$(curl -fsS -o /dev/null -w '%{redirect_url}' "$api")" && [ -n "$url" ] \
    || { erro "Não foi possível consultar $api"; return 1; }
  soma="$(curl -fsSL "$url.sha256.txt" | cut -d' ' -f1)" || { erro "Não foi possível obter o checksum do JDK."; return 1; }
  baixar_e_extrair "$url" "$soma" "$FERRAMENTAS/jdk"
}

titulo "Java (JDK $JAVA_MINIMO)"
V="$(versao_java)"
if [ "$V" -ge "$JAVA_MINIMO" ]; then
  ok "JDK $V encontrado em ${JAVA_HOME:-$(command -v java)}"
else
  [ "$V" -gt 0 ] && aviso "JDK $V encontrado, mas é necessário o $JAVA_MINIMO ou superior."
  [ "$V" -eq 0 ] && aviso "JDK não encontrado (é preciso o JDK completo, com o compilador javac)."
  if confirmar "Baixar o Eclipse Temurin $JAVA_MINIMO para .ferramentas/jdk?"; then
    if ! instalar_jdk; then
      erro "Não foi possível baixar o JDK. Verifique a conexão com a internet ou instale o"
      erro "JDK $JAVA_MINIMO manualmente (https://adoptium.net) e rode o instalador novamente."
      exit 1
    fi
    unset JAVA_HOME; carregar_ambiente
    ok "JDK $(versao_java) instalado em $JAVA_HOME"
  else
    erro "Sem o JDK $JAVA_MINIMO o Code Analyzer não funciona."; exit 1
  fi
fi

# ----------------------------------------------------------------- Python
criar_venv() {
  local py="$1"
  rm -rf "$VENV"
  if ! "$py" -m venv "$VENV" >/dev/null 2>&1; then
    rm -rf "$VENV"
    return 1
  fi
}

titulo "Python 3 + pytest + coverage.py"
PY="$(comando_python)"
if [ -z "$PY" ]; then
  aviso "Python 3.$PYTHON_MINIMO ou superior não encontrado."
  if confirmar "Instalar o Python pelo gerenciador de pacotes do sistema (pode pedir a senha)?"; then
    instalar_pacotes "python3 python3-venv" "python" "python" || exit 1
    PY="$(comando_python)"
  fi
  [ -n "$PY" ] || { erro "Sem Python os testes Python não serão executados."; }
fi
if [ -n "$PY" ]; then
  ok "$("$PY" --version 2>&1) em $(command -v "$PY")"
  if [ -x "$VENV/bin/python" ] && "$VENV/bin/python" -c "import pytest, coverage" >/dev/null 2>&1; then
    ok "pytest e coverage.py já instalados em .ferramentas/python"
  else
    # Ambiente virtual próprio: não mexe no Python do sistema (PEP 668)
    if ! criar_venv "$PY"; then
      aviso "O módulo venv do Python não está disponível."
      if [ "$SO" = linux ] && command -v apt-get >/dev/null 2>&1 \
        && confirmar "Instalar o pacote python3-venv (pode pedir a senha)?"; then
        instalar_pacotes "python3-venv" "" "" || true
      fi
      criar_venv "$PY" || { erro "Não foi possível criar o ambiente virtual Python."; exit 1; }
    fi
    "$VENV/bin/python" -m pip install --disable-pip-version-check --quiet --upgrade pytest coverage
    ok "pytest $("$VENV/bin/python" -c 'import pytest;print(pytest.__version__)') e coverage $("$VENV/bin/python" -c 'import coverage;print(coverage.__version__)') instalados em .ferramentas/python"
  fi
  carregar_ambiente
fi

# ----------------------------------------------------------------- Node.js
instalar_node() {
  local base="https://nodejs.org/dist/latest-v$NODE_MINIMO.x" linha arquivo soma
  linha="$(curl -fsSL "$base/SHASUMS256.txt" | grep " node-v[0-9.]*-$SO_NODE-$ARQ_NODE.tar.gz$" | head -1)" || true
  [ -n "$linha" ] || { erro "Não foi possível obter a lista de versões do Node.js $NODE_MINIMO ($base)."; return 1; }
  soma="${linha%% *}"
  arquivo="${linha##* }"
  baixar_e_extrair "$base/$arquivo" "$soma" "$FERRAMENTAS/node"
}

titulo "Node.js $NODE_MINIMO"
V="$(versao_node)"
if [ "${V:-0}" -ge "$NODE_MINIMO" ]; then
  ok "Node.js $(node --version) em $(command -v node)"
else
  [ "${V:-0}" -gt 0 ] && aviso "Node.js $(node --version) encontrado; a cobertura de JavaScript exige o $NODE_MINIMO ou superior."
  [ "${V:-0}" -eq 0 ] && aviso "Node.js não encontrado."
  if confirmar "Baixar o Node.js $NODE_MINIMO para .ferramentas/node?"; then
    if instalar_node; then
      carregar_ambiente
      ok "Node.js $(node --version) instalado em .ferramentas/node"
    else
      aviso "Node.js não instalado: os testes JavaScript não serão executados (instale-o em https://nodejs.org)."
    fi
  fi
fi

# ----------------------------------------------------------------- Go
instalar_go() {
  local versao arquivo soma
  versao="$(curl -fsSL 'https://go.dev/VERSION?m=text' | head -1)" && [ -n "$versao" ] \
    || { erro "Não foi possível consultar a versão atual do Go em go.dev."; return 1; }
  arquivo="$versao.$SO_GO-$ARQ_GO.tar.gz"
  soma="$(curl -fsSL "https://dl.google.com/go/$arquivo.sha256")" || { erro "Não foi possível obter o checksum do Go."; return 1; }
  baixar_e_extrair "https://dl.google.com/go/$arquivo" "$soma" "$FERRAMENTAS/go"
}

titulo "Go"
V="$(versao_go)"
if [ "${V:-0}" -ge "$GO_MINIMO" ]; then
  ok "$(go version) em $(command -v go)"
else
  [ "${V:-0}" -gt 0 ] && aviso "Go 1.$V encontrado; é necessário o 1.$GO_MINIMO ou superior."
  [ "${V:-0}" -eq 0 ] && aviso "Go não encontrado."
  if confirmar "Baixar a versão estável do Go para .ferramentas/go?"; then
    if instalar_go; then
      carregar_ambiente
      ok "$(go version) instalado em .ferramentas/go"
    else
      aviso "Go não instalado: os testes Go não serão executados (instale-o em https://go.dev/dl)."
    fi
  fi
fi

# ----------------------------------------------------------------- compilação
if [ "$COMPILAR" = 1 ]; then
  if tem_codigo_fonte; then
    titulo "Compilando o Code Analyzer"
    compilar || { erro "A compilação falhou (veja as mensagens acima)."; exit 1; }
    ok "Programa gerado em app/build/libs/code-analyzer.jar"
  elif [ -f "$JAR" ]; then
    titulo "Code Analyzer"
    ok "Programa já compilado (versão pronta)."
  else
    erro "Pacote incompleto: não há o programa (app/build/libs/code-analyzer.jar) nem o código-fonte."
    erro "Baixe o Code Analyzer novamente (veja o README)."
    exit 1
  fi
fi

# ----------------------------------------------------------------- IA (Ollama)
OLLAMA_PID=""
parar_ollama_temporario() { # encerra o "ollama serve" aberto só para a instalação
  if [ -n "$OLLAMA_PID" ]; then kill "$OLLAMA_PID" 2>/dev/null || true; OLLAMA_PID=""; fi
}
trap parar_ollama_temporario EXIT

memoria_gb() { # memória RAM total, arredondada
  local bytes=0
  if [ "$SO" = mac ]; then bytes="$(sysctl -n hw.memsize 2>/dev/null || echo 0)"
  else bytes="$(awk '/^MemTotal:/ { print $2 * 1024 }' /proc/meminfo 2>/dev/null || echo 0)"; fi
  echo $(( (${bytes:-0} + 536870912) / 1073741824 ))
}

tamanho_modelo() {
  case "$1" in
    *:3b) echo "cerca de 1,9 GB" ;;
    *:7b) echo "cerca de 4,7 GB" ;;
    *:14b) echo "cerca de 9 GB" ;;
    *) echo "alguns GB" ;;
  esac
}

instalar_ollama() {
  if [ "$SO" = mac ]; then
    if command -v brew >/dev/null 2>&1; then
      brew install ollama
    else
      erro "Baixe o Ollama em https://ollama.com/download, abra-o e rode o instalador novamente."
      return 1
    fi
  else
    # Script oficial do Ollama: instala o programa e, com systemd, deixa o serviço rodando
    curl -fsSL https://ollama.com/install.sh | sh
  fi
}

# Alternativa em nuvem, oferecida quando o usuário não quer (ou não consegue) usar o Ollama
pedir_chave_groq() {
  [ "$SIM" = 0 ] && [ -t 0 ] || return 1
  echo "  Alternativa: a API da Groq (gratuita, na nuvem). Crie uma chave em https://console.groq.com/keys"
  echo "  e cole abaixo, ou deixe em branco para configurar depois."
  local chave
  read -r -s -p "  Chave da API da Groq: " chave || true
  echo
  [ -n "$chave" ] || return 1
  definir_env IA_PROVEDOR groq
  definir_env IA_API_KEY "$chave"
  remover_env IA_MODELO      # o modelo e o endereço do Ollama não valem para a Groq
  remover_env IA_BASE_URL
  ok "Groq configurada: chave salva em .env (somente o seu usuário pode ler este arquivo)."
}

sem_ia() {
  pedir_chave_groq && return 0
  aviso "Sem IA: o programa abre, mas só gera testes depois que o Ollama estiver instalado"
  aviso "(rode ./instalar.sh de novo) ou que uma chave de API for configurada no .env."
}

configurar_ia() {
  titulo "IA"
  local provedor modelo memoria
  provedor="$(provedor_ia)"
  if [ "$FORCAR_OLLAMA" = 1 ] && [ "$provedor" != ollama ]; then
    definir_env IA_PROVEDOR ollama
    remover_env IA_MODELO      # eram do provedor anterior
    remover_env IA_BASE_URL
    provedor="$(provedor_ia)"
    [ "$provedor" = ollama ] || aviso "A variável de ambiente IA_PROVEDOR=$provedor tem prioridade sobre o .env."
  fi
  if [ "$provedor" != ollama ]; then
    ok "IA configurada: $provedor. Para usar a IA local (Ollama), rode: ./instalar.sh --ollama"
    return 0
  fi

  echo "  A IA roda no seu computador com o Ollama: gratuita, sem chave de API e sem enviar o código para fora."
  if ! command -v ollama >/dev/null 2>&1 && ! ollama_respondendo; then
    aviso "Ollama não encontrado."
    if confirmar "Instalar o Ollama (https://ollama.com; pode pedir a senha)?" && instalar_ollama \
      && command -v ollama >/dev/null 2>&1; then
      ok "Ollama instalado."
    else
      aviso "Ollama não instalado."
      sem_ia
      return 0
    fi
  fi

  if ! ollama_respondendo; then
    if iniciar_ollama "$FERRAMENTAS/ollama.log"; then
      ok "Servidor do Ollama aberto temporariamente para baixar o modelo."
    else
      parar_ollama_temporario
      erro "O Ollama não respondeu em $(url_ollama) (veja .ferramentas/ollama.log)."
      sem_ia
      return 0
    fi
  fi
  ok "Ollama respondendo em $(url_ollama)"

  modelo="$(config_ia IA_MODELO)"
  if [ -z "$modelo" ]; then
    memoria="$(memoria_gb)"
    if [ "$memoria" -ge 24 ]; then modelo="qwen2.5-coder:14b"
    elif [ "$memoria" -ge 8 ]; then modelo="qwen2.5-coder:7b"
    else modelo="qwen2.5-coder:3b"; fi
    echo "  Memória RAM: ${memoria} GB → modelo escolhido: $modelo (dá para trocar em IA_MODELO no .env)"
  fi

  if modelo_baixado "$modelo"; then
    ok "Modelo $modelo já baixado."
  elif ! command -v ollama >/dev/null 2>&1; then
    aviso "Baixe o modelo no computador do Ollama com: ollama pull $modelo"
  elif confirmar "Baixar o modelo $modelo ($(tamanho_modelo "$modelo"); só na primeira vez)?"; then
    if OLLAMA_HOST="$(url_ollama)" ollama pull "$modelo"; then
      ok "Modelo $modelo baixado."
    else
      aviso "Não foi possível baixar o modelo agora. Tente depois com: ollama pull $modelo"
    fi
  else
    aviso "Sem o modelo a IA não responde. Baixe-o depois com: ollama pull $modelo"
  fi
  parar_ollama_temporario

  definir_env IA_PROVEDOR ollama
  definir_env IA_MODELO "$modelo"
  ok "Configuração salva em .env (IA_PROVEDOR=ollama, IA_MODELO=$modelo)."
}

if [ "$CONFIGURAR_IA" = 1 ]; then
  configurar_ia
fi

# ----------------------------------------------------------------- atalho
# Texto seguro para o campo Exec de um arquivo .desktop (entre aspas)
escapar_desktop() {
  local t="$1"
  t="${t//\\/\\\\}"; t="${t//\"/\\\"}"; t="${t//\$/\\\$}"; t="${t//\`/\\\`}"; t="${t//%/%%}"
  printf '%s' "$t"
}

criar_atalho() {
  if [ "$SO" = mac ]; then
    [ -d "$HOME/Desktop" ] || return 0
    local atalho="$HOME/Desktop/Code Analyzer.command"
    printf '#!/bin/bash\n# Atalho do Code Analyzer (criado pelo instalar.sh)\nexec %q\n' "$RAIZ/iniciar.sh" > "$atalho"
    chmod +x "$atalho"
    ok "Atalho criado na Mesa: \"Code Analyzer\" (dois cliques para abrir)."
  else
    local menu="${XDG_DATA_HOME:-$HOME/.local/share}/applications" mesa="" arquivo
    mkdir -p "$menu"
    arquivo="$menu/code-analyzer.desktop"
    {
      echo "[Desktop Entry]"
      echo "Type=Application"
      echo "Name=Code Analyzer"
      echo "Comment=Gera, executa e explica testes unitários com IA"
      echo "Exec=\"$(escapar_desktop "$RAIZ/iniciar.sh")\""
      echo "Path=$RAIZ"
      echo "Terminal=true"
      echo "Icon=utilities-terminal"
      echo "Categories=Development;"
    } > "$arquivo"
    chmod +x "$arquivo"
    command -v xdg-user-dir >/dev/null 2>&1 && mesa="$(xdg-user-dir DESKTOP 2>/dev/null || true)"
    if [ -n "$mesa" ] && [ "$mesa" != "$HOME" ] && [ -d "$mesa" ]; then
      cp "$arquivo" "$mesa/code-analyzer.desktop"
      chmod +x "$mesa/code-analyzer.desktop"
      command -v gio >/dev/null 2>&1 && gio set "$mesa/code-analyzer.desktop" metadata::trusted true >/dev/null 2>&1 || true
      ok "Atalho \"Code Analyzer\" criado no menu de aplicativos e na área de trabalho."
    else
      ok "Atalho \"Code Analyzer\" criado no menu de aplicativos."
    fi
  fi
}

if [ "$ATALHO" = 1 ]; then
  titulo "Atalho"
  criar_atalho || aviso "Não foi possível criar o atalho; abra o programa com ./iniciar.sh"
fi

# ----------------------------------------------------------------- resumo
titulo "Resumo"
printf '  %-10s %s\n' "Java" "$(javac -version 2>&1 | grep '^javac' | head -1)"
if python_com_pytest; then
  printf '  %-10s %s\n' "Python" "$("$(comando_python)" --version 2>&1) + pytest + coverage"
else
  printf '  %-10s %s\n' "Python" "não instalado (testes Python não serão executados)"
fi
printf '  %-10s %s\n' "Node.js" "$(command -v node >/dev/null 2>&1 && node --version || echo 'não instalado (testes JavaScript não serão executados)')"
printf '  %-10s %s\n' "Go" "$(command -v go >/dev/null 2>&1 && go env GOVERSION || echo 'não instalado (testes Go não serão executados)')"
if [ "$(provedor_ia)" = ollama ]; then
  if ! command -v ollama >/dev/null 2>&1 && ! ollama_respondendo; then
    printf '  %-10s %s\n' "IA" "Ollama não instalado (o programa não gera testes até configurar a IA)"
  else
    printf '  %-10s %s\n' "IA" "Ollama, modelo $(modelo_ollama)"
  fi
else
  printf '  %-10s %s\n' "IA" "$(provedor_ia)"
fi
echo
mkdir -p "$FERRAMENTAS" && date '+%Y-%m-%d %H:%M:%S' > "$MARCA_INSTALADO"
if [ "$PELO_INICIAR" = 1 ]; then
  ok "Instalação concluída. Abrindo o programa…"
else
  ok "Instalação concluída. Para abrir o programa, use o atalho \"Code Analyzer\" ou execute: ./iniciar.sh"
fi
