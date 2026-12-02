#!/bin/sh

# SPDX-FileCopyrightText: 2026 The Semantifyr Authors
#
# SPDX-License-Identifier: EPL-2.0

set -eu

cd "$(dirname "$0")"

# the environment overrides .env, which keeps the last tag that became healthy
export IMAGE_TAG="$1"

docker compose pull --quiet
docker compose up -d --remove-orphans --wait --wait-timeout 180
sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=$IMAGE_TAG/" .env
echo "deployed $IMAGE_TAG"
