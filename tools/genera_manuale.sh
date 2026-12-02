#!/usr/bin/env bash
#
# Genera doc/Manuale_Tecnico.docx a partire da doc/Manuale_Tecnico.md,
# incorporando i diagrammi Mermaid come immagini.
#
# Requisiti:
#   - pandoc           (https://pandoc.org/installing.html)
#   - npx + Node.js    (per rendere i diagrammi con @mermaid-js/mermaid-cli)
#
# Uso:
#   ./tools/genera_manuale.sh
#   PANDOC=/percorso/pandoc ./tools/genera_manuale.sh
#
set -euo pipefail

cd "$(dirname "$0")/.."

PANDOC="${PANDOC:-pandoc}"
MD="doc/Manuale_Tecnico.md"
MD_ILL="doc/Manuale_Tecnico_illustrato.md"
DIAGRAMMI="doc/diagrammi"
OUT="doc/Manuale_Tecnico.docx"

if ! command -v "$PANDOC" >/dev/null 2>&1; then
    echo "ERRORE: pandoc non trovato. Definisci PANDOC=/percorso/pandoc oppure installalo." >&2
    exit 1
fi

mkdir -p "$DIAGRAMMI"

# 1. Estrae i blocchi ```mermaid``` in doc/diagrammi/diagramma-NN.mmd
rm -f "$DIAGRAMMI"/*.mmd "$DIAGRAMMI"/*.png 2>/dev/null || true
awk '
/^```mermaid/ {inb=1; n++; f=sprintf("'"$DIAGRAMMI"'/diagramma-%02d.mmd", n); next}
/^```/ && inb {inb=0; next}
inb {print > f}
END {if (n>0) print "Blocchi Mermaid estratti: " n > "/dev/stderr"}
' "$MD"

# 2. Renderizza i diagrammi con mermaid-cli (se disponibile)
CONFIG_PUPPETEER="$(mktemp)"
printf '{ "args": ["--no-sandbox", "--disable-setuid-sandbox"] }\n' > "$CONFIG_PUPPETEER"

if command -v npx >/dev/null 2>&1; then
    for f in "$DIAGRAMMI"/*.mmd; do
        [ -e "$f" ] || continue
        base="${f%.mmd}"
        echo "Rendering $base.png ..."
        npx -y @mermaid-js/mermaid-cli -p "$CONFIG_PUPPETEER" -s 2 -i "$f" -o "$base.png"
    done
else
    echo "AVVISO: npx non disponibile; i diagrammi resteranno come blocchi di codice." >&2
fi
rm -f "$CONFIG_PUPPETEER"

# 3. Sostituisce i blocchi Mermaid con riferimenti alle immagini renderizzate
awk '
/^```mermaid/ {inb=1; n++; next}
/^```/ && inb {inb=0; printf "![](diagrammi/diagramma-%02d.png){ width=6.5in }\n\n", n; next}
inb {next}
{print}
' "$MD" > "$MD_ILL"

# 4. Converte in DOCX (con indice). Le immagini sono risolte rispetto a doc/.
(cd doc && "$PANDOC" "$(basename "$MD_ILL")" -o "$(basename "$OUT")" \
    --toc --toc-depth=3 --highlight-style=tango --resource-path=.)

echo "Fatto: $OUT"
