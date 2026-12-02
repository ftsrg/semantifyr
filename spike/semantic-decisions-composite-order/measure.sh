#!/bin/sh
# usage: measure.sh <output directory> <optimization: all|none> <shape>... ; verifies every case of every model on nuXmv, one run at a time
set -u
here=$(cd "$(dirname "$0")" && pwd)
output=$1
optimization=$2
shift 2
for shape in "$@"; do
    case $shape in
        today) models=today ;;
        rank) models=rank ;;
        *) models=written ;;
    esac
    for model in "$here/cases/$models"/case*.semantifyr; do
        name=$(basename "$model" .semantifyr)
        directory="$output/$optimization/$shape/$name"
        mkdir -p "$directory"
        LOG_LEVEL=info "$here/semantifyr.sh" "$shape" verify "$model" -d "$directory" --portfolio nuxmv-ic3-invar --optimization "$optimization" --json > "$directory/verify.jsonl" 2> "$directory/verify.log"
        echo "$shape $name exit $?"
        rm -f "$here/cases/$models/$name.inlined.semantifyr"
    done
done
