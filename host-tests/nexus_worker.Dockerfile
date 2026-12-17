FROM python:3.11-slim
RUN apt-get update && apt-get install -y --no-install-recommends git default-jdk-headless && rm -rf /var/lib/apt/lists/*
RUN pip install --no-cache-dir cryptography==42.0.8 sympy==1.14.0 mpmath==1.3.0 networkx==3.6.1 packaging==25.0
COPY nexus_worker_checks.py /opt/genesis/host_checks.py
