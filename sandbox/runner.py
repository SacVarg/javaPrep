#!/usr/bin/env python3
"""Isolated Java execution runner for the Coding Playground.

This service is intentionally separate from the Spring Boot backend. It must be
deployed as its own locked-down container (no network, read-only rootfs, dropped
capabilities, memory/CPU/PID limits). It enforces per-request compile/run
timeouts, output caps and filesystem limits; the container runtime is still
required for kernel-level isolation (namespaces, cgroups, no-network).
"""

import hmac
import json
import os
import re
import resource
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

RUNNER_TOKEN = os.environ.get("RUNNER_TOKEN", "")
MAX_CODE_CHARS = int(os.environ.get("RUNNER_MAX_CODE_CHARS", "40000"))
MAX_STDIN_CHARS = int(os.environ.get("RUNNER_MAX_STDIN_CHARS", "20000"))
MAX_TIMEOUT_SECONDS = int(os.environ.get("RUNNER_MAX_TIMEOUT_SECONDS", "5"))
MAX_OUTPUT_BYTES = int(os.environ.get("RUNNER_MAX_OUTPUT_BYTES", "65536"))
MAX_FILE_BYTES = 1_048_576
COMPILE_TIMEOUT_SECONDS = int(os.environ.get("RUNNER_COMPILE_TIMEOUT_SECONDS", "10"))
MAX_PROCESSES = max(8, int(os.environ.get("RUNNER_MAX_PROCESSES", "32")))
TMP_ROOT = os.environ.get("RUNNER_TMP_DIR", "/tmp")
SUPPORTED_LANGUAGES = {"JAVA"}
JAVA_IDENTIFIER = re.compile(r"^[A-Za-z_$][A-Za-z0-9_$]*$")


def cap_text(path, limit=MAX_OUTPUT_BYTES):
    try:
        with open(path, "rb") as fh:
            data = fh.read(limit + 1)
        if len(data) > limit:
            return data[:limit].decode("utf-8", errors="replace") + "\n…[output truncated]"
        return data.decode("utf-8", errors="replace")
    except FileNotFoundError:
        return ""


def apply_limits(cpu_seconds):
    os.setsid()

    def limit(resource_id, value):
        try:
            resource.setrlimit(resource_id, (value, value))
        except (ValueError, OSError):
            pass

    limit(resource.RLIMIT_CPU, cpu_seconds)
    limit(resource.RLIMIT_FSIZE, MAX_FILE_BYTES)
    limit(resource.RLIMIT_NOFILE, 64)
    limit(resource.RLIMIT_NPROC, MAX_PROCESSES)
    limit(resource.RLIMIT_CORE, 0)


def kill_group(process):
    try:
        os.killpg(os.getpgid(process.pid), signal.SIGKILL)
    except Exception:
        try:
            process.kill()
        except Exception:
            pass


def run_command(command, cwd, stdin_data, stdout_path, stderr_path, timeout_seconds, cpu_seconds):
    with open(stdout_path, "wb") as out, open(stderr_path, "wb") as err:
        process = subprocess.Popen(
            command,
            cwd=cwd,
            stdin=subprocess.PIPE,
            stdout=out,
            stderr=err,
            env={
                "PATH": "/opt/java/openjdk/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "HOME": cwd,
                "TMPDIR": cwd,
                "LANG": "C.UTF-8",
                "LC_ALL": "C.UTF-8",
            },
            preexec_fn=lambda: apply_limits(cpu_seconds),
        )
    timed_out = False
    try:
        process.communicate(input=stdin_data, timeout=timeout_seconds)
    except subprocess.TimeoutExpired:
        timed_out = True
        kill_group(process)
        try:
            process.communicate(timeout=1)
        except Exception:
            pass
    return process.returncode, timed_out


def execute_java(code, stdin_data, timeout_seconds, file_name="Main.java", main_class="Main"):
    workdir = tempfile.mkdtemp(prefix="playground-", dir=TMP_ROOT)
    try:
        source_path = os.path.join(workdir, file_name)
        with open(source_path, "w", encoding="utf-8") as fh:
            fh.write(code)
        classes_dir = os.path.join(workdir, "classes")
        os.makedirs(classes_dir, mode=0o700, exist_ok=True)
        compile_out = os.path.join(workdir, "compile.out")
        compile_err = os.path.join(workdir, "compile.err")
        compile_exit, compile_timeout = run_command(
            ["javac", "-J-Xmx192m", "-J-XX:MaxMetaspaceSize=96m", "-encoding", "UTF-8",
             "-d", classes_dir, source_path],
            workdir, b"", compile_out, compile_err,
            COMPILE_TIMEOUT_SECONDS, COMPILE_TIMEOUT_SECONDS,
        )
        compiler_output = (cap_text(compile_out) + cap_text(compile_err)).strip()
        if compile_timeout:
            return {
                "status": "TIMEOUT", "stdout": "", "stderr": "", "compilerOutput": compiler_output,
                "exitCode": None, "durationMs": 0, "timedOut": True,
                "message": "Compilation timed out in the isolated sandbox.",
            }
        if compile_exit != 0:
            return {
                "status": "FAILED", "stdout": "", "stderr": "", "compilerOutput": compiler_output,
                "exitCode": compile_exit, "durationMs": 0, "timedOut": False,
                "message": "Compilation failed.",
            }

        stdout_path = os.path.join(workdir, "stdout.txt")
        stderr_path = os.path.join(workdir, "stderr.txt")
        started = time.monotonic()
        exit_code, timed_out = run_command(
            ["java", "-Xmx128m", "-Xss512k", "-XX:MaxMetaspaceSize=64m",
             "-XX:ReservedCodeCacheSize=32m", "-XX:+UseSerialGC", "-Dfile.encoding=UTF-8",
             "-cp", classes_dir, main_class],
            workdir, stdin_data.encode("utf-8"), stdout_path, stderr_path,
            timeout_seconds, max(1, timeout_seconds + 1),
        )
        duration_ms = int((time.monotonic() - started) * 1000)
        stdout = cap_text(stdout_path)
        stderr = cap_text(stderr_path)
        if timed_out:
            return {
                "status": "TIMEOUT", "stdout": stdout, "stderr": stderr, "compilerOutput": compiler_output,
                "exitCode": None, "durationMs": duration_ms, "timedOut": True,
                "message": f"Execution exceeded the {timeout_seconds}s limit and was terminated.",
            }
        return {
            "status": "COMPLETED", "stdout": stdout, "stderr": stderr, "compilerOutput": compiler_output,
            "exitCode": exit_code, "durationMs": duration_ms, "timedOut": False,
            "message": "Executed in the isolated sandbox.",
        }
    finally:
        shutil.rmtree(workdir, ignore_errors=True)


class RunnerHandler(BaseHTTPRequestHandler):
    server_version = "PlaygroundSandbox/1.0"

    def log_message(self, fmt, *args):
        # Never log code or stdin contents.
        sys.stderr.write("sandbox-request " + (fmt % args) + "\n")

    def _send_json(self, status, payload):
        body = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/health":
            self._send_json(200, {"status": "UP", "service": "playground-sandbox"})
        else:
            self._send_json(404, {"error": "not_found"})

    def do_POST(self):
        if self.path != "/run":
            self._send_json(404, {"error": "not_found"})
            return
        auth = self.headers.get("Authorization", "")
        if not auth.startswith("Bearer ") or not hmac.compare_digest(auth[7:].strip(), RUNNER_TOKEN):
            self._send_json(401, {"error": "unauthorized"})
            return
        try:
            content_length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            content_length = 0
        if content_length <= 0 or content_length > 300_000:
            self._send_json(400, {"error": "invalid_request_size"})
            return
        try:
            payload = json.loads(self.rfile.read(content_length).decode("utf-8"))
        except Exception:
            self._send_json(400, {"error": "invalid_json"})
            return
        language = str(payload.get("language", "")).upper()
        code = payload.get("code", "")
        stdin_data = payload.get("stdin", "")
        if language not in SUPPORTED_LANGUAGES:
            self._send_json(400, {"error": "unsupported_language",
                                  "message": "This runner currently supports JAVA only."})
            return
        if not isinstance(code, str) or not isinstance(stdin_data, str):
            self._send_json(400, {"error": "invalid_payload"})
            return
        if len(code) > MAX_CODE_CHARS or len(stdin_data) > MAX_STDIN_CHARS:
            self._send_json(400, {"error": "payload_too_large",
                                  "message": "Code or stdin exceeds the configured limit."})
            return
        file_name = payload.get("fileName", "Main.java")
        main_class = payload.get("mainClass", "Main")
        if not isinstance(file_name, str) or not file_name.endswith(".java") or not JAVA_IDENTIFIER.fullmatch(file_name[:-5]):
            self._send_json(400, {"error": "invalid_file_name",
                                  "message": "fileName must be a simple Java source file name such as Main.java."})
            return
        if not isinstance(main_class, str) or not JAVA_IDENTIFIER.fullmatch(main_class):
            self._send_json(400, {"error": "invalid_main_class",
                                  "message": "mainClass must be a simple Java class name such as Main."})
            return
        try:
            requested_timeout = int(payload.get("timeoutSeconds", MAX_TIMEOUT_SECONDS))
        except Exception:
            requested_timeout = MAX_TIMEOUT_SECONDS
        timeout_seconds = max(1, min(MAX_TIMEOUT_SECONDS, requested_timeout))
        try:
            result = execute_java(code, stdin_data, timeout_seconds, file_name, main_class)
            self._send_json(200, result)
        except Exception as exc:
            # Do not leak host details.
            sys.stderr.write(f"sandbox-error {type(exc).__name__}\n")
            self._send_json(500, {"error": "execution_error",
                                  "message": "The sandbox failed to run the submission."})


def main():
    if len(RUNNER_TOKEN) < 16:
        sys.stderr.write("RUNNER_TOKEN must be set to a strong value of at least 16 characters.\n")
        sys.exit(2)
    port = int(os.environ.get("PORT", "8080"))
    server = ThreadingHTTPServer(("0.0.0.0", port), RunnerHandler)
    server.daemon_threads = True
    sys.stderr.write(f"playground sandbox listening on :{port}\n")
    server.serve_forever()


if __name__ == "__main__":
    main()
