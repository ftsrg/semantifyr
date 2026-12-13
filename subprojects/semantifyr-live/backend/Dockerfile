# SPDX-FileCopyrightText: 2026 The Semantifyr Authors
#
# SPDX-License-Identifier: EPL-2.0

FROM eclipse-temurin:25-jre-noble

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl gcc libc6-dev libgomp1 libmpfr-dev spin tini \
 && apt-get clean \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --create-home semantifyr

COPY build/install/semantifyr-live-backend /opt/semantifyr/backend
COPY build/staging /opt/semantifyr/staging
COPY build/shipped-theta-xsts-cli /opt/theta-xsts-cli

ENV PATH="/opt/theta-xsts-cli:${PATH}"

ENV SEMANTIFYR_LIVE_SEMANTIC_LIBRARIES_DIR=/opt/semantifyr/staging/semantic-libraries
ENV SEMANTIFYR_LIVE_WEB_ROOT_DIR=/opt/semantifyr/staging/web
ENV SEMANTIFYR_LIVE_PORT=8080
ENV SEMANTIFYR_LIVE_ROOT_WORK_DIR=/tmp/semantifyr

EXPOSE 8080

USER semantifyr

# the JVM does not reap the descendants a killed backend leaves orphaned
ENTRYPOINT ["/usr/bin/tini", "--", "/opt/semantifyr/backend/bin/semantifyr-live-backend", "start"]
