#!/usr/bin/env bash
# Teste le garde-fou scripts/verifier-version.sh sur de faux dépôts (dossiers temporaires).
# Lancé par CodeMagic (workflow de tests) et à la main : bash scripts/test-verifier-version.sh
set -uo pipefail
SCRIPT="$(cd "$(dirname "$0")" && pwd)/verifier-version.sh"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
fails=0

make_repo() { # $1 = dossier, $2 = version, $3 = titre anglais, $4 = titre français
  mkdir -p "$1"
  printf 'org.gradle.parallel=true\ncyrava.version=%s\n' "$2" > "$1/gradle.properties"
  printf '# Changelog (English)\n\n%s\n\n- a\n\n## 1.1.0 beta 4\n\n# Journal des versions\n\n%s\n\n- a\n\n## 1.1.0 bêta 4 (27/11/2026)\n' \
    "$3" "$4" > "$1/CHANGELOG.md"
}
expect() { # $1 = attendu (ok|refus), $2 = description, $3 = dossier
  if bash "$SCRIPT" "$3" > "$TMP/log" 2>&1; then got=ok; else got=refus; fi
  if [ "$got" = "$1" ]; then echo "✅ $2 : $got"; else echo "❌ $2 : $got au lieu de $1"; cat "$TMP/log"; fails=$((fails + 1)); fi
}

make_repo "$TMP/a" "1.2" "## 1.2 (13/12/2026)" "## 1.2 (13/12/2026)";                 expect ok    "numéro et journal identiques" "$TMP/a"
make_repo "$TMP/b" "1.2" "## 1.2" "## 1.2";                                             expect ok    "titres sans date" "$TMP/b"
make_repo "$TMP/c" "1.2.1" "## 1.2.1 (20/12/2026)" "## 1.2.1 (20/12/2026)";             expect ok    "correction 1.2.1" "$TMP/c"
make_repo "$TMP/d" "1.1.0-beta.4" "## 1.1.0-beta.4" "## 1.1.0-beta.4";                  expect refus "ancien numéro long" "$TMP/d"
make_repo "$TMP/e" "1.2" "## Next version (in progress)" "## Prochaine version (en cours)"; expect refus "section en cours pas renommée" "$TMP/e"
make_repo "$TMP/f" "1.2" "## 1.2 (13/12/2026)" "## Prochaine version (en cours)";       expect refus "partie française oubliée" "$TMP/f"
make_repo "$TMP/g" "1.3" "## 1.2 (13/12/2026)" "## 1.2 (13/12/2026)";                   expect refus "numéro changé, journal pas mis à jour" "$TMP/g"
make_repo "$TMP/h" "1.2" "## 1.2.1 (20/12/2026)" "## 1.2.1 (20/12/2026)";               expect refus "1.2 ne doit pas valider le titre 1.2.1" "$TMP/h"
make_repo "$TMP/i" "1.2" "## 1x2 (13/12/2026)" "## 1x2 (13/12/2026)";                   expect refus "le point n'est pas un joker" "$TMP/i"
make_repo "$TMP/j" "" "## 1.2" "## 1.2";                                                 expect refus "numéro absent" "$TMP/j"

echo "Échecs : $fails"
exit "$fails"
