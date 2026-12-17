# shellcheck shell=bash disable=SC2034
# Funções e variáveis compartilhadas por instalar.sh e iniciar.sh (Linux e macOS).
# Uso: source scripts/ambiente.sh  (a variável RAIZ deve apontar para a raiz do projeto)

FERRAMENTAS="$RAIZ/.ferramentas"
VENV="$FERRAMENTAS/python"
JAR="$RAIZ/app/build/libs/code-analyzer.jar"
MARCA_INSTALADO="$FERRAMENTAS/instalado"   # criado pelo instalar.sh ao terminar

JAVA_MINIMO=21
NODE_MINIMO=22
GO_MINIMO=21     # Go 1.21
PYTHON_MINIMO=9  # Python 3.9

if [ -t 1 ]; then
  C_OK=$'\033[32m'; C_AVISO=$'\033[33m'; C_ERRO=$'\033[31m'; C_TITULO=$'\033[1;34m'; C_FIM=$'\033[0m'
else
  C_OK=''; C_AVISO=''; C_ERRO=''; C_TITULO=''; C_FIM=''
fi
titulo() { printf '\n%s==> %s%s\n' "$C_TITULO" "$*" "$C_FIM"; }
ok()     { printf '  %s✔%s %s\n' "$C_OK" "$C_FIM" "$*"; }
aviso()  { printf '  %s!%s %s\n' "$C_AVISO" "$C_FIM" "$*"; }
erro()   { printf '  %s✖%s %s\n' "$C_ERRO" "$C_FIM" "$*" >&2; }

# Coloca no PATH as ferramentas instaladas pelo instalar.sh (têm prioridade sobre as do sistema).
carregar_ambiente() {
  if [ -d "$FERRAMENTAS/jdk/Contents/Home" ]; then
    export JAVA_HOME="$FERRAMENTAS/jdk/Contents/Home"      # JDK para macOS
  elif [ -x "$FERRAMENTAS/jdk/bin/java" ]; then
    export JAVA_HOME="$FERRAMENTAS/jdk"
  fi
  [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ] && PATH="$JAVA_HOME/bin:$PATH"
  [ -x "$FERRAMENTAS/node/bin/node" ] && PATH="$FERRAMENTAS/node/bin:$PATH"
  [ -x "$FERRAMENTAS/go/bin/go" ] && PATH="$FERRAMENTAS/go/bin:$PATH"
  [ -x "$VENV/bin/python" ] && PATH="$VENV/bin:$PATH"
  export PATH
  # Sem JAVA_HOME definido, usa o JDK do sistema que está no PATH
  if [ -z "${JAVA_HOME:-}" ] && command -v javac >/dev/null 2>&1; then
    local javac_real
    javac_real="$(command -v javac)"
    javac_real="$(readlink -f "$javac_real" 2>/dev/null || python3 -c 'import os,sys;print(os.path.realpath(sys.argv[1]))' "$javac_real" 2>/dev/null || echo "$javac_real")"
    export JAVA_HOME="${javac_real%/bin/javac}"
  fi
}

# A pasta tem o código-fonte (clone do repositório) ou só o programa pronto (pacote de uma versão)?
tem_codigo_fonte() { [ -f "$RAIZ/gradlew" ] && [ -d "$RAIZ/app/src" ]; }

# Compila o programa (bootJar) com o Gradle do projeto
compilar() {
  (cd "$RAIZ" && bash ./gradlew --no-daemon -q bootJar)
}

# Versão principal de cada ferramenta (0 se ausente)
versao_java() {
  if ! command -v java >/dev/null 2>&1 || ! command -v javac >/dev/null 2>&1; then echo 0; return; fi
  local v
  v="$(javac -version 2>&1 | sed -n 's/^javac \([0-9]*\).*/\1/p' | head -1)"
  echo "${v:-0}"
}
versao_node() {
  command -v node >/dev/null 2>&1 || { echo 0; return; }
  node --version 2>/dev/null | sed -n 's/^v\([0-9]*\).*/\1/p'
}
versao_go() { # versão menor do Go 1.x
  command -v go >/dev/null 2>&1 || { echo 0; return; }
  local v
  v="$(go env GOVERSION 2>/dev/null | sed -n 's/^go1\.\([0-9]*\).*/\1/p')"
  echo "${v:-0}"
}
comando_python() { # python3 (ou python) com versão suficiente
  local c
  for c in python3 python; do
    if command -v "$c" >/dev/null 2>&1 \
      && "$c" -c "import sys; sys.exit(0 if sys.version_info >= (3, $PYTHON_MINIMO) else 1)" >/dev/null 2>&1; then
      echo "$c"; return
    fi
  done
}
python_com_pytest() {
  local py
  py="$(comando_python)"
  [ -n "$py" ] && "$py" -c "import pytest, coverage" >/dev/null 2>&1
}

# ----------------------------------------------------------------- IA (Ollama)
ARQ_ENV="$RAIZ/.env"
MODELO_OLLAMA_PADRAO="qwen2.5-coder:7b"

# config_ia <NOME>: valor de uma configuração (variável de ambiente ou, se não houver, arquivo .env)
config_ia() {
  local valor="${!1:-}"
  if [ -z "$valor" ] && [ -f "$ARQ_ENV" ]; then
    valor="$(sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$ARQ_ENV" | tail -1 | tr -d '\r')"
    valor="${valor%\"}"; valor="${valor#\"}"
  fi
  printf '%s' "$valor"
}

# Provedor de IA em uso, com a mesma regra do programa: IA_PROVEDOR; se vazio, "personalizado"
# quando há IA_BASE_URL, "groq" quando há uma chave de API e "ollama" nos demais casos.
provedor_ia() {
  local p
  p="$(config_ia IA_PROVEDOR | tr '[:upper:]' '[:lower:]')"
  if [ -n "$p" ]; then echo "$p"
  elif [ -n "$(config_ia IA_BASE_URL)" ]; then echo personalizado
  elif [ -n "$(config_ia IA_API_KEY)$(config_ia GROQ_API_KEY)$(config_ia OPENAI_API_KEY)" ]; then echo groq
  else echo ollama; fi
}

url_ollama() { # endereço do Ollama, sem barra nem /v1 no final
  local u
  u="$(config_ia IA_BASE_URL)"
  u="${u:-http://localhost:11434}"
  u="${u%/}"; u="${u%/v1}"
  echo "${u%/}"
}

modelo_ollama() {
  local m
  m="$(config_ia IA_MODELO)"
  echo "${m:-$MODELO_OLLAMA_PADRAO}"
}

ollama_respondendo() {
  curl -fsS -m 3 -o /dev/null "$(url_ollama)/api/tags" 2>/dev/null
}

# modelo_baixado <modelo>: o modelo aparece na lista do Ollama? ("nome" equivale a "nome:latest")
modelo_baixado() {
  local m="$1" lista
  [ "${m#*:}" = "$m" ] && m="$m:latest"
  lista="$(curl -fsS -m 5 "$(url_ollama)/api/tags" 2>/dev/null)" || return 1
  printf '%s' "$lista" | grep -Fq "\"name\":\"$m\""
}

# iniciar_ollama <arquivo de log>: abre "ollama serve" em segundo plano e espera responder (até 30 s).
# Define OLLAMA_PID com o processo iniciado.
iniciar_ollama() {
  OLLAMA_PID=""
  command -v ollama >/dev/null 2>&1 || return 1
  mkdir -p "$(dirname "$1")"
  nohup ollama serve >"$1" 2>&1 &
  OLLAMA_PID=$!
  local i
  for i in $(seq 1 60); do
    ollama_respondendo && return 0
    kill -0 "$OLLAMA_PID" 2>/dev/null || { OLLAMA_PID=""; return 1; }
    sleep 0.5
  done
  return 1
}

# definir_env <NOME> <valor>: grava ou substitui a linha NOME=valor no .env, mantendo as demais
definir_env() ( # subshell: o umask vale só aqui
  umask 077
  [ -f "$ARQ_ENV" ] || echo "# Configuração local do Code Analyzer (não versionada). Veja o README para as opções." > "$ARQ_ENV"
  tmp="$(mktemp "$ARQ_ENV.XXXXXX")"
  grep -v "^[[:space:]]*$1[[:space:]]*=" "$ARQ_ENV" > "$tmp" || true
  printf '%s=%s\n' "$1" "$2" >> "$tmp"
  mv "$tmp" "$ARQ_ENV"
)

# remover_env <NOME>: apaga a linha NOME=... do .env, se existir
remover_env() {
  [ -f "$ARQ_ENV" ] || return 0
  local tmp
  tmp="$(mktemp "$ARQ_ENV.XXXXXX")"
  grep -v "^[[:space:]]*$1[[:space:]]*=" "$ARQ_ENV" > "$tmp" || true
  mv "$tmp" "$ARQ_ENV"
}
