#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
version=1.25.2
suma=25157797a0a972c2290b5bc71530c4f7ad646458025e3484412a6e5a9b8c9aa6
cache="${XDG_CACHE_HOME:-$HOME/.cache}/sotransco"
jar="$cache/google-java-format-$version-all-deps.jar"
mkdir -p "$cache"
if [[ ! -f "$jar" ]]; then
    curl -fsSL "https://repo.maven.apache.org/maven2/com/google/googlejavaformat/google-java-format/$version/${jar##*/}" -o "$jar"
fi
echo "$suma  $jar" | sha256sum -c -
case "${1:---check}" in
    --check) opciones=(--dry-run --set-exit-if-changed) ;;
    --write) opciones=(--replace) ;;
    *) echo "Uso: $0 [--check|--write]" >&2; exit 2 ;;
esac
find sotransco-backend/src -name '*.java' -print0 |
    xargs -0 java -jar "$jar" --aosp "${opciones[@]}"
