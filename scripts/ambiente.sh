# shellcheck shell=bash disable=SC2034
# Funções e variáveis compartilhadas por instalar.sh e iniciar.sh (Linux e macOS).
# Uso: source scripts/ambiente.sh  (a variável RAIZ deve apontar para a raiz do projeto)

FERRAMENTAS="$RAIZ/.ferramentas"
VENV="$FERRAMENTAS/python"
JAR="$RAIZ/app/build/libs/code-analyzer.jar"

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
