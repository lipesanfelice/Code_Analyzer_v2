#!/usr/bin/env bash
# =============================================================================
#  Code Analyzer — baixa, instala e abre o programa com um único comando
#  (Linux e macOS). Cole no terminal:
#
#    curl -fsSL https://raw.githubusercontent.com/lipesanfelice/Code_Analyzer_v2/main/baixar.sh | bash
#
#  O programa fica em ~/CodeAnalyzer (para outra pasta, defina CODE_ANALYZER_DIR).
#  Rodar o comando de novo atualiza o programa, mantendo as configurações (.env)
#  e as ferramentas já instaladas (.ferramentas).
#  Depois da primeira vez, abra pelo atalho "Code Analyzer" ou com ./iniciar.sh.
# =============================================================================
set -euo pipefail

REPOSITORIO="lipesanfelice/Code_Analyzer_v2"
DESTINO="${CODE_ANALYZER_DIR:-$HOME/CodeAnalyzer}"
PRONTA="https://github.com/$REPOSITORIO/releases/latest/download/code-analyzer.tar.gz"
FONTE="https://github.com/$REPOSITORIO/archive/refs/heads/main.tar.gz"

if [ -t 1 ]; then T=$'\033[1;34m'; E=$'\033[31m'; F=$'\033[0m'; else T=''; E=''; F=''; fi
titulo() { printf '\n%s==> %s%s\n' "$T" "$*" "$F"; }
erro() { printf '  %s✖%s %s\n' "$E" "$F" "$*" >&2; }

for c in curl tar; do
  command -v "$c" >/dev/null 2>&1 || { erro "O comando $c é necessário. Instale-o e rode de novo."; exit 1; }
done

# Não mistura o programa com uma pasta que já tem outras coisas
if [ -e "$DESTINO" ] && [ ! -f "$DESTINO/iniciar.sh" ] && [ -n "$(ls -A "$DESTINO" 2>/dev/null)" ]; then
  erro "A pasta $DESTINO já existe e não é do Code Analyzer."
  erro "Escolha outra: CODE_ANALYZER_DIR=~/outra-pasta e rode o comando de novo."
  exit 1
fi

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

titulo "Baixando o Code Analyzer"
if curl -fsSL --retry 3 -o "$TMP/pacote.tar.gz" "$PRONTA" 2>/dev/null; then
  echo "  versão pronta mais recente (já compilada)"
else
  echo "  nenhuma versão pronta publicada; baixando o código-fonte (será compilado na instalação)"
  curl -fL --retry 3 --progress-bar -o "$TMP/pacote.tar.gz" "$FONTE" \
    || { erro "Não foi possível baixar o Code Analyzer. Verifique a conexão com a internet."; exit 1; }
fi
mkdir "$TMP/x"
tar -xzf "$TMP/pacote.tar.gz" -C "$TMP/x" --strip-components=1 \
  || { erro "O arquivo baixado está corrompido. Tente de novo."; exit 1; }

titulo "Copiando para $DESTINO"
mkdir -p "$DESTINO"
# Troca as pastas do programa inteiras (sem deixar arquivos de versões antigas);
# .env e .ferramentas não vêm no pacote e são mantidos.
for pasta in app scripts gradle; do
  rm -rf "${DESTINO:?}/$pasta"
done
cp -R "$TMP/x/." "$DESTINO/"
chmod +x "$DESTINO"/*.sh "$DESTINO/gradlew" 2>/dev/null || true
echo "  pronto"

# O comando chega pelo "| bash": as perguntas do instalador são lidas do terminal
if (exec </dev/tty) 2>/dev/null; then
  bash "$DESTINO/instalar.sh" --pelo-iniciar </dev/tty
  exec bash "$DESTINO/iniciar.sh" </dev/tty
else
  bash "$DESTINO/instalar.sh" --pelo-iniciar
  exec bash "$DESTINO/iniciar.sh"
fi
