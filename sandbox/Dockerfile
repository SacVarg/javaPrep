# syntax=docker/dockerfile:1
# Hardened, standalone Java execution sandbox for the Coding Playground.
# The container MUST be run with the restrictive flags documented in README.md
# (private/internal network with no external egress, read-only rootfs, tmpfs /tmp,
# dropped capabilities, memory, CPU and PID limits). Do not publish it publicly;
# put a private TLS ingress in front and keep it independent from the Spring Boot API.
FROM eclipse-temurin:21-jdk-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 sandbox \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin sandbox

WORKDIR /app
COPY runner.py /app/runner.py
RUN chmod 0555 /app/runner.py

USER 10001:10001
ENV PYTHONDONTWRITEBYTECODE=1 \
    PORT=8080 \
    RUNNER_TMP_DIR=/tmp
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD python3 -c "import os,urllib.request,sys; sys.exit(0 if urllib.request.urlopen('http://127.0.0.1:'+os.environ.get('PORT','8080')+'/health', timeout=3).status == 200 else 1)"
ENTRYPOINT ["python3", "/app/runner.py"]
