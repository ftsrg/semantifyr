#!/bin/sh
#
# SPDX-FileCopyrightText: 2026 The Semantifyr Authors
#
# SPDX-License-Identifier: EPL-2.0
#

if [ "$1" = "compile" ]; then
    exec cp "$4" "$3"
fi

while [ $# -gt 1 ]; do
    if [ "$1" = "--artifact-directory" ]; then
        artifacts=$2
    fi
    shift
done
parts=$(grep -c "    part part" "$1")

case $(command -v nuXmv) in
    */only-spin/nuXmv) largest=2 ;;
    *) largest=4 ;;
esac
if [ "$parts" -le "$largest" ]; then
    verdict=Passed
else
    verdict=Timeout
fi

mkdir -p "$artifacts/case"
cat > "$artifacts/case/report.json" <<EOF
{
    "kind": "run",
    "verificationCase": "case",
    "portfolioId": "smart",
    "optimization": {},
    "timeout": "PT1M",
    "result": {
        "metadata": { "backendId": null, "startedAt": "2026-12-24T08:00:00Z" },
        "verdict": "$verdict",
        "metrics": {}
    }
}
EOF
