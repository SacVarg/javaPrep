# Isolated Coding Playground Sandbox

The Spring Boot backend **never compiles or executes submitted code**. Both Coding Practice
("Run Code" against seeded sample test cases, plus custom stdin/expected-output runs) and the
embedded Coding Practice → **Java Playground** tab (scratch Java with stdin and the `/api/playground`
API) share one backend proxy, `CodeExecutionService`, which calls this separate runner service
configured through:

```
PLAYGROUND_RUNNER_ENABLED=true
PLAYGROUND_RUNNER_URL=https://your-runner-host
PLAYGROUND_RUNNER_TOKEN=<strong shared secret, 16+ chars>
```

`SandboxRunnerClient` refuses non-loopback HTTP URLs, never follows redirects, sends a bearer
token, and returns a clear `UNAVAILABLE` result with no fallback when the runner is disabled,
unconfigured or unreachable. The runner token stays in backend configuration and is never sent
to the frontend. **Do not add local `ProcessBuilder`/`javac` execution to the main API** — public
hosting such as Render's web service cannot safely isolate untrusted code in the app process.

## Why a separate service?

Untrusted Java needs kernel-level isolation: separate mount/network/PID namespaces, cgroups for
CPU/memory, no external network egress, a read-only root filesystem, a non-root user, dropped
capabilities and hard kill timeouts. The included `runner.py` enforces per-request compile/run
timeouts, CPU/file/open-file/process limits, output caps and temporary workspace cleanup, while
the container runtime enforces network and kernel-level isolation.

For higher-assurance multi-tenant use, run each submission in a fresh gVisor/Kata sandbox or
microVM (for example one Kubernetes Job per request) rather than sharing one long-lived container.
The Python/JDK subprocess limits are defense-in-depth for a trusted single-tenant runner, not a
replacement for a container sandbox boundary.

## Deploying the runner

Deploy `sandbox/` as its own service, completely separate from the Spring Boot API and database.
The runner does **not** need outbound internet access, but the backend must be able to reach its
HTTP ingress. A correctly configured deployment therefore looks like:

```
backend --HTTPS--> private TLS ingress --HTTP--> runner:8080
                         (TLS + bearer token)
```

The runner container is attached only to a private/internal network shared with the ingress and
has no default route to the internet. Example (all hardening flags are required):

```bash
docker build -t java-prep-sandbox ./sandbox
docker network create --internal java-prep-sandbox-net
docker run -d --name java-prep-sandbox \
  --network java-prep-sandbox-net \
  --read-only \
  --tmpfs /tmp:rw,nosuid,nodev,size=64m \
  --cap-drop ALL \
  --security-opt no-new-privileges:true \
  --pids-limit 64 \
  --memory 512m --memory-swap 512m \
  --cpus 1 \
  --user 10001:10001 \
  -e RUNNER_TOKEN='replace-with-a-long-random-secret' \
  java-prep-sandbox
```

Important networking notes:

- Do **not** combine `--network none` with a published port or an attempt to call the runner from
  the backend: `--network none` removes all connectivity, including the ingress path. Use an
  `--internal` network (or equivalent private service mesh/network policy) so the ingress can
  reach the runner while external egress is blocked.
- Do **not** publish the runner port publicly (`-p 0.0.0.0:...`) and do not expose it without the
  bearer token. Place a private TLS ingress/reverse proxy in front of it and give the backend the
  HTTPS URL (for example `https://runner.internal:8443`) plus the same token. The backend client
  rejects plain HTTP for every non-loopback host.
- Attach the TLS ingress to both the backend's network and the runner's internal network, or use
  your platform's private service mesh. Restrict the runner's ingress policy so only the backend
  can connect, and deny outbound connections from the runner at the container/network-policy
  layer. Use a certificate trusted by the backend JVM (private CA or platform mesh certificate).
- `http://127.0.0.1:8090` is accepted only for local development on the same host. If you use
  that loopback exception, bind the port to loopback only and enforce host firewall/egress rules;
  it is not a substitute for the production container/network isolation above.
- If your platform cannot provide this isolation (for example Render's free web service cannot
  run privileged container runtimes or separate hardened VMs, and Render private services do not
  provide gVisor/microVM isolation or enforce outbound-egress denial), keep
  `PLAYGROUND_RUNNER_ENABLED=false`. Both Coding Practice and Coding Playground remain usable for
  editing and sample comparison and clearly report that secure execution is unavailable. No
  unsafe in-process fallback is used.
- A suitable separate hosting pattern is GKE Standard with a gVisor (`runsc`) node pool and
  Dataplane V2 NetworkPolicy (or another gVisor/Kata/Firecracker-based platform): put the runner
  pod in its own namespace with a default-deny ingress/egress NetworkPolicy that allows inbound
  traffic only from the authenticated ingress and denies all egress, mount `/tmp` as a size-limited
  tmpfs/emptyDir while keeping the root filesystem read-only, and run as UID 10001 with all
  capabilities dropped. Put a TLS ingress in front (backend-only access, exact backend CA
  trusted in the JVM) and set the three `PLAYGROUND_*` env vars only after `/health` and an
  authenticated `/run` smoke test succeed. See docs/DEPLOYMENT.md for the verification steps.

## Protocol

Environment knobs: `RUNNER_TOKEN` (required, 16+ chars), `PORT` (default 8080),
`RUNNER_TMP_DIR` (default `/tmp`), `RUNNER_MAX_CODE_CHARS` (40000),
`RUNNER_MAX_STDIN_CHARS` (20000), `RUNNER_MAX_TIMEOUT_SECONDS` (5),
`RUNNER_COMPILE_TIMEOUT_SECONDS` (10), `RUNNER_MAX_OUTPUT_BYTES` (65536), and
`RUNNER_MAX_PROCESSES` (32; lower/keep conservative unless the host requires more).

`POST /run` with `Authorization: Bearer <RUNNER_TOKEN>`:

```json
{"language":"JAVA","code":"public class Main { ... }","stdin":"2 3\n","timeoutSeconds":5,"fileName":"Main.java","mainClass":"Main"}
```

`fileName` (a simple `*.java` basename) and `mainClass` (a simple Java identifier) are optional
and default to `Main.java` / `Main`; the backend supplies `Solution.java` or `LRUCache.java`, etc.,
for Coding Practice skeletons. The runner rejects path traversal or invalid identifiers with
HTTP 400. Code is capped at 40,000 chars by default (backend caps at 20,000) and stdin at 20,000
chars; output is capped at 64 KiB and workspaces are always removed in `finally`.

Response:

```json
{
  "status": "COMPLETED",
  "stdout": "5\n",
  "stderr": "",
  "compilerOutput": "",
  "exitCode": 0,
  "durationMs": 180,
  "timedOut": false,
  "message": "Executed in the isolated sandbox."
}
```

`GET /health` returns `{"status":"UP","service":"playground-sandbox"}` for liveness/health
checks (the Dockerfile also defines a `HEALTHCHECK`). Compiled output is not persisted between
requests. Coding Practice problems whose skeleton is a method or stateful class are run by
appending a server-side hidden harness (see `CodingHarness.java`) that invokes the learner's
method on each seeded test case; learner code is still compiled and executed only in this
sandbox. The runner currently accepts Java source files only; extend it with per-language
handlers for future languages while keeping the same backend contract.
