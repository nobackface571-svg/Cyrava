#!/usr/bin/env bash
# Garde-fou de publication (13/12/2026) : avant de signer un APK, vérifie que le numéro de version
# de gradle.properties (cyrava.version) est un numéro court de publication (1.2, 1.3… ou 1.2.1)
# et qu'il est bien le PREMIER titre de version du journal (CHANGELOG.md), dans la partie anglaise
# ET dans la partie française. Si on a oublié de changer le numéro, ou de renommer la section
# « Next version (in progress) » / « Prochaine version (en cours) », la compilation signée s'arrête.
# Usage : bash scripts/verifier-version.sh [dossier du dépôt]   (par défaut : le dépôt lui-même)
set -uo pipefail
ROOT=${1:-"$(dirname "$0")/.."}
PROPS="$ROOT/gradle.properties"
LOG="$ROOT/CHANGELOG.md"

if [ ! -f "$PROPS" ] || [ ! -f "$LOG" ]; then
  echo "ERREUR : gradle.properties ou CHANGELOG.md introuvable dans $ROOT"
  exit 1
fi

VERSION="$(sed -n 's/^cyrava\.version=//p' "$PROPS" | tr -d '[:space:]')"
if [ -z "$VERSION" ]; then
  echo "ERREUR : cyrava.version absent de gradle.properties"
  exit 1
fi
echo "Numéro dans gradle.properties : $VERSION"

# Numéros courts seulement (règle du 10/12/2026) : 1.2, 1.3… ; 1.2.1 accepté pour une correction.
if ! printf '%s\n' "$VERSION" | grep -Eq '^[0-9]+\.[0-9]+(\.[0-9]+)?$'; then
  echo "ERREUR : « $VERSION » n'est pas un numéro de publication court (exemples : 1.2, 1.3, 1.2.1)."
  echo "Changez cyrava.version dans gradle.properties avant de compiler une version signée."
  exit 1
fi

# Premier titre « ## » de chaque partie du journal : anglaise (« # Changelog ») puis française
# (« # Journal des versions »). Il doit valoir « ## <numéro> » ou commencer par « ## <numéro> ».
# Comparaison en texte simple (pas d'expression régulière : les points du numéro ne sont pas des jokers).
first_heading() { # $1 = titre « # » de la partie
  awk -v part="$1" '
    index($0, part) == 1 { inside = 1; next }
    inside && /^# / { exit }
    inside && /^## / { print; exit }
  ' "$LOG"
}

fails=0
check_part() { # $1 = titre de la partie, $2 = nom lisible
  local heading
  heading="$(first_heading "$1")"
  if [ -z "$heading" ]; then
    echo "ERREUR : partie « $2 » du journal introuvable, ou sans titre de version."
    fails=$((fails + 1))
  elif [ "$heading" = "## $VERSION" ] || [ "${heading#"## $VERSION "}" != "$heading" ]; then
    echo "OK : partie « $2 » du journal : $heading"
  else
    echo "ERREUR : partie « $2 » du journal : le premier titre est « $heading », il devrait être « ## $VERSION (date) »."
    echo "         Renommez la section en cours avec le numéro $VERSION, ou changez cyrava.version."
    fails=$((fails + 1))
  fi
}
check_part "# Changelog" "anglais"
check_part "# Journal des versions" "français"

if [ "$fails" -ne 0 ]; then
  echo "Version signée refusée : numéro et journal des versions ne correspondent pas."
  exit 1
fi
echo "OK : la version $VERSION est prête à être signée."
