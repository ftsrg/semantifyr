#!/bin/sh
# usage: semantifyr.sh <shape: today|flags|choice|rank> <command> <model> [options...]
set -eu
here=$(cd "$(dirname "$0")" && pwd)
worktree=$(cd "$here/../.." && pwd)
default="$worktree/subprojects/frontends/sysml/models/libraries/default"
shape=$1
command=$2
shift 2
if [ "$shape" = today ]; then
    actions="$default/Actions.semantifyr"
else
    actions="$here/library/$shape/Actions.semantifyr"
fi
set -- --log-level "${LOG_LEVEL:-warn}" "$command" "$@" -l "$actions"
for file in "$default"/*.semantifyr; do
    if [ "$(basename "$file")" != Actions.semantifyr ]; then
        set -- "$@" -l "$file"
    fi
done
exec "$worktree/subprojects/semantifyr-cli/build/install/semantifyr/bin/semantifyr" "$@"
