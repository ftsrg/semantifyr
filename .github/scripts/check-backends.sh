#!/bin/sh

# SPDX-FileCopyrightText: 2026 The Semantifyr Authors
#
# SPDX-License-Identifier: EPL-2.0

set -eu

available() {
    case "$1" in
        spin)
            # spin -V answers without gcc, and pan refuses to run when gcc's long size differs from spin's
            model=$(mktemp -d)
            printf 'active proctype P() { skip }\n' > "$model/model.pml"
            (cd "$model" && spin -a model.pml && gcc -o pan pan.c && ./pan) > "$model/output" 2>&1
            status=$?
            [ "$status" -eq 0 ] || cat "$model/output" >&2
            rm -rf "$model"
            return "$status"
            ;;
        nuxmv) nuXmv -h > /dev/null 2>&1; [ $? -eq 2 ] ;;
        uppaal)
            # verifyta answers -v without a licence and refuses only a verification
            model=$(mktemp -d)
            printf '<nta><template><name>P</name><location id="a"/><init ref="a"/></template><system>system P;</system><queries><query><formula>A[] true</formula></query></queries></nta>\n' > "$model/model.xml"
            verifyta -q -s "$model/model.xml" > "$model/output" 2>&1
            status=$?
            [ "$status" -eq 0 ] || cat "$model/output" >&2
            rm -rf "$model"
            return "$status"
            ;;
        docker) [ "$(docker info --format '{{.OSType}}' 2> /dev/null)" = linux ] ;;
        *) echo "unknown backend $1, expected spin, nuxmv, uppaal or docker" >&2; exit 64 ;;
    esac
}

missing=0
for backend in "$@"; do
    if available "$backend"; then
        echo "$backend: available"
    else
        echo "$backend is missing" >&2
        missing=1
    fi
done
exit "$missing"
