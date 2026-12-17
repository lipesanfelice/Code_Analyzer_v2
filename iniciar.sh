#!/usr/bin/env bash
# =============================================================================
#  Code Analyzer — inicializador para Linux e macOS
#
#  Na primeira execução, roda o instalar.sh para instalar o que faltar.
#  Coloca no PATH as ferramentas instaladas pelo instalar.sh (JDK, Python com
#  pytest/coverage, Node.js e Go), confere o que está disponível, abre o Ollama
#  (a IA local) se ele ainda não estiver rodando, recompila o programa se o
#  código mudou, inicia o servidor e abre o navegador.
#  Para encerrar, pressione Ctrl+C (o Ollama aberto por este script também é fechado).
#
#  Uso:  ./iniciar.sh [opções]
#        --porta N         porta HTTP (padrão: PORT do .env ou do ambiente, ou 8080)
#        --sem-navegador   não abre o navegador
#    -h, --ajuda           mostra esta ajuda
#
#  A IA e as demais configurações ficam no arquivo .env (veja o README).
# =============================================================================
set -euo pipefail

RAIZ="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=scripts/ambiente.sh
source "$RAIZ/scripts/ambiente.sh"

PORTA="$(config_ia PORT)"   # variável de ambiente PORT ou PORT= no .env
PORTA="${PORTA:-8080}"
NAVEGADOR=1
while [ $# -gt 0 ]; do
  case "$1" in
    --porta) PORTA="${2:?informe o número da porta}"; shift ;;
    --porta=*) PORTA="${1#*=}" ;;
    --sem-navegador) NAVEGADOR=0 ;;
    -h|--ajuda) sed -n '2,18p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) erro "Opção desconhecida: $1 (use --ajuda)"; exit 2 ;;
  esac
  shift
done

carregar_ambiente

# ----------------------------------------------------------------- primeira execução
if [ ! -f "$MARCA_INSTALADO" ] || [ "$(versao_java)" -lt "$JAVA_MINIMO" ] || { [ ! -f "$JAR" ] && ! tem_codigo_fonte; }; then
  titulo "Primeira execução: instalando o que o Code Analyzer precisa"
  if ! bash "$RAIZ/instalar.sh" --pelo-iniciar; then
    erro "A instalação não terminou. Corrija o problema indicado acima e abra o programa de novo."
    exit 1
  fi
  carregar_ambiente
fi

# ----------------------------------------------------------------- ferramentas
titulo "Ferramentas"
V="$(versao_java)"
if [ "$V" -lt "$JAVA_MINIMO" ]; then
  erro "JDK $JAVA_MINIMO não encontrado. Execute ./instalar.sh primeiro."
  exit 1
fi
ok "Java $V (testes Java)"
if python_com_pytest; then
  ok "$("$(comando_python)" --version 2>&1) + pytest + coverage (testes Python)"
else
  aviso "Python com pytest não encontrado: os testes Python não serão executados."
fi
V="$(versao_node)"
if [ "${V:-0}" -ge "$NODE_MINIMO" ]; then
  ok "Node.js $(node --version) (testes JavaScript)"
elif [ "${V:-0}" -ge 18 ]; then
  aviso "Node.js $(node --version): os testes JavaScript rodam, mas sem cobertura (requer o $NODE_MINIMO)."
else
  aviso "Node.js $NODE_MINIMO não encontrado: os testes JavaScript não serão executados."
fi
if [ "$(versao_go)" -ge "$GO_MINIMO" ]; then
  ok "$(go env GOVERSION) (testes Go)"
else
  aviso "Go não encontrado: os testes Go não serão executados."
fi

# ----------------------------------------------------------------- IA
OLLAMA_PID=""
parar_ollama() { # só o Ollama que este script abriu
  if [ -n "$OLLAMA_PID" ]; then kill "$OLLAMA_PID" 2>/dev/null || true; OLLAMA_PID=""; fi
}
PROVEDOR="$(provedor_ia)"
titulo "IA ($PROVEDOR)"
if [ "$PROVEDOR" = ollama ]; then
  MODELO="$(modelo_ollama)"
  if ollama_respondendo; then
    ok "Ollama rodando em $(url_ollama)"
  elif ! command -v ollama >/dev/null 2>&1; then
    aviso "Ollama não instalado: o programa abre, mas não gera testes. Rode ./instalar.sh (ou veja https://ollama.com)."
  else
    trap parar_ollama EXIT
    if iniciar_ollama "$FERRAMENTAS/ollama.log"; then
      ok "Ollama iniciado em $(url_ollama) (será fechado junto com o Code Analyzer)"
    else
      parar_ollama
      aviso "Não foi possível abrir o Ollama (veja .ferramentas/ollama.log); tente rodar \"ollama serve\" em outro terminal."
    fi
  fi
  if ollama_respondendo; then
    if modelo_baixado "$MODELO"; then
      ok "Modelo $MODELO"
    else
      aviso "O modelo $MODELO não está baixado. Baixe-o com: ollama pull $MODELO"
    fi
  fi
elif [ "$PROVEDOR" != personalizado ] && [ -z "$(config_ia IA_API_KEY)$(config_ia GROQ_API_KEY)$(config_ia OPENAI_API_KEY)" ]; then
  aviso "Chave da API da IA não configurada: defina IA_API_KEY no arquivo .env (ou use o Ollama: ./instalar.sh --ollama)."
else
  ok "Usando o provedor $PROVEDOR (configurado no .env ou nas variáveis de ambiente)"
fi

# ----------------------------------------------------------------- compilação
cd "$RAIZ"
if tem_codigo_fonte && { [ ! -f "$JAR" ] || [ -n "$(find app/src app/build.gradle gradle/libs.versions.toml -newer "$JAR" -print -quit 2>/dev/null)" ]; }; then
  titulo "Compilando o Code Analyzer (o código mudou desde a última compilação)"
  compilar || { erro "A compilação falhou (veja as mensagens acima)."; exit 1; }
  ok "Programa gerado em app/build/libs/code-analyzer.jar"
fi

# ----------------------------------------------------------------- servidor
porta_ocupada() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }
abrir_navegador() {
  [ "$NAVEGADOR" = 1 ] || return 0
  if command -v xdg-open >/dev/null 2>&1; then xdg-open "$1" >/dev/null 2>&1 &
  elif command -v open >/dev/null 2>&1; then open "$1"
  elif command -v wslview >/dev/null 2>&1; then wslview "$1"
  fi
}

if porta_ocupada "$PORTA"; then
  if command -v curl >/dev/null 2>&1 && curl -fs "http://localhost:$PORTA/api/info" 2>/dev/null | grep -q '"versao"'; then
    ok "O Code Analyzer já está rodando em http://localhost:$PORTA"
    abrir_navegador "http://localhost:$PORTA/"
    exit 0
  fi
  ORIGINAL="$PORTA"
  for p in $(seq $((PORTA + 1)) $((PORTA + 20))); do
    porta_ocupada "$p" || { PORTA="$p"; break; }
  done
  [ "$PORTA" != "$ORIGINAL" ] || { erro "A porta $ORIGINAL está ocupada. Use --porta para escolher outra."; exit 1; }
  aviso "A porta $ORIGINAL está ocupada; usando a porta $PORTA."
fi

titulo "Iniciando o servidor em http://localhost:$PORTA"
export PORT="$PORTA"
java -jar "$JAR" &
PID=$!
encerrar() {
  trap - INT TERM EXIT
  if kill -0 "$PID" 2>/dev/null; then
    echo
    echo "Encerrando o Code Analyzer…"
    kill "$PID" 2>/dev/null || true
    wait "$PID" 2>/dev/null || true
  fi
  parar_ollama
}
trap encerrar INT TERM EXIT

for _ in $(seq 1 180); do
  if ! kill -0 "$PID" 2>/dev/null; then
    wait "$PID" || true
    erro "O servidor terminou durante a inicialização (veja as mensagens acima)."
    exit 1
  fi
  porta_ocupada "$PORTA" && break
  sleep 1
done
porta_ocupada "$PORTA" || { erro "O servidor não respondeu a tempo."; exit 1; }

echo
ok "Code Analyzer pronto em ${C_TITULO}http://localhost:$PORTA${C_FIM}  —  pressione Ctrl+C para encerrar."
echo
abrir_navegador "http://localhost:$PORTA/"
wait "$PID" || true
