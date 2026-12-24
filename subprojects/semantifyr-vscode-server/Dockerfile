FROM jupyterhub/singleuser:latest

USER root
RUN apt-get update && \
    apt-get install -y --no-install-recommends libgomp1 libmpfr-dev openjdk-25-jre && \
    apt-get clean && sudo rm -rf /var/lib/apt/lists/*

ARG CODE_SERVER_VERSION=4.151.0
ARG CODE_SERVER_SHA256=91df6a8166151ff511b353a9e6b55eb07ac510c72f22d1ec2b6283e97a3bdd1a
RUN wget -q https://github.com/coder/code-server/releases/download/v${CODE_SERVER_VERSION}/code-server-${CODE_SERVER_VERSION}-linux-amd64.tar.gz \
 && echo "${CODE_SERVER_SHA256}  code-server-${CODE_SERVER_VERSION}-linux-amd64.tar.gz" | sha256sum -c - \
 && tar xzf code-server-${CODE_SERVER_VERSION}-linux-amd64.tar.gz \
 && mv code-server-${CODE_SERVER_VERSION}-linux-amd64 /opt/code-server \
 && ln -s /opt/code-server/bin/code-server /usr/local/bin/code-server \
 && rm -f code-server-${CODE_SERVER_VERSION}-linux-amd64.tar.gz

ADD examples /home/jovyan/examples
RUN chown -R jovyan /home/jovyan/examples

ADD theta-xsts-cli/ /theta-xsts-cli/
ENV PATH="$PATH:/theta-xsts-cli/"

USER jovyan

RUN pip3 install --no-cache-dir jupyter-server-proxy
ADD jupyter_server_config.py /etc/jupyter/jupyter_server_config.py

ADD extensions/ /extensions/
RUN code-server --install-extension /extensions/semantifyr-*.vsix
RUN code-server --install-extension /extensions/syside-vscode.vsix
