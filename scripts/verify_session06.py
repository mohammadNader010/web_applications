#!/usr/bin/env python3
"""Run packaged Spring Boot labs on disposable ports/databases (Python standard library only)."""
import contextlib
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1] / "session06-spring-boot"
JAVA = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"


def request(base, path, method="GET", body=None, content_type="application/json", expected=200):
    data = body.encode() if isinstance(body, str) else json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(base + path, data=data, method=method, headers={"Content-Type": content_type})
    try:
        response = urllib.request.urlopen(req, timeout=15)
    except urllib.error.HTTPError as error:
        response = error
    with response:
        text = response.read().decode()
        assert response.status == expected, (path, response.status, expected, text)
        return json.loads(text) if "json" in response.headers.get("Content-Type", "") and text else text


@contextlib.contextmanager
def server(lab, directory, ready, *args):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    jar = ROOT / lab / "target" / f"{lab}-1.0.jar"
    assert jar.exists(), f"Build first: mvn -f {ROOT / 'pom.xml'} clean package"
    with tempfile.TemporaryFile(mode="w+") as log:
        process = subprocess.Popen([JAVA, "-jar", str(jar), f"--server.port={port}", *args],
                                   cwd=directory, stdout=log, stderr=subprocess.STDOUT)
        base = f"http://127.0.0.1:{port}"
        try:
            deadline = time.monotonic() + 60
            while True:
                if process.poll() is not None:
                    raise RuntimeError(f"{lab} exited with {process.returncode}")
                try:
                    request(base, ready)
                    break
                except (OSError, AssertionError):
                    if time.monotonic() > deadline:
                        raise TimeoutError(f"{lab} did not become ready")
                    time.sleep(0.2)
            yield base
        except BaseException:
            log.seek(0)
            print(log.read())
            raise
        finally:
            process.terminate()
            try:
                process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait()


def main():
    with tempfile.TemporaryDirectory(prefix="session06-smoke-") as directory:
        with server("lab01-layers", directory, "/kv") as base:
            request(base, "/kv", "POST", "city=damascus", "text/plain", 201)
            assert request(base, "/kv/city") == "damascus"
            request(base, "/stats", expected=404)  # Intentional component-scan exercise.
        with server("lab01-layers", directory, "/kv", "--spring.profiles.active=prod") as base:
            request(base, "/kv", "POST", "lang=java", "text/plain", 201)
            assert request(base, "/kv/lang") == "java"
        print("PASS Lab 01: dev/prod startup and HTTP reads/writes; unscanned stats exercise preserved")

        with server("lab02-jpa", directory, "/info") as first:
            request(first, "/kv/city", "PUT", {"value": "damascus"}, expected=201)
            request(first, "/kv/city", "PUT", {"value": "damascus"})
            request(first, "/kv/batch", "POST", {"entries": [
                {"key": "a1", "value": "1"}, {"key": "a2", "value": "2"},
                {"key": "bad key", "value": "3"}]}, expected=400)
            assert request(first, "/kv?prefix=a") == []
            with server("lab02-jpa", directory, "/info", "--kv.node-name=node-B") as second:
                assert request(second, "/kv/city")["value"] == "damascus"
        with server("lab02-jpa", directory, "/info") as base:
            assert request(base, "/kv/city")["value"] == "damascus"
        print("PASS Lab 02: statuses, batch rollback, two servers sharing H2 and persistence after restart")

        # Start once to let Hibernate create the supplied schema, then insert accounts via SQL.
        with server("lab-challenge", directory, "/accounts") as base:
            assert request(base, "/accounts") == []
        jar = ROOT / "lab-challenge/target/lab-challenge-1.0.jar"
        with zipfile.ZipFile(jar) as archive:
            entry = next(n for n in archive.namelist() if n.startswith("BOOT-INF/lib/h2-") and n.endswith(".jar"))
            driver = Path(directory) / "h2.jar"
            driver.write_bytes(archive.read(entry))
        sql = ("insert into bank_account(id,owner,balance,version) values "
               "('ACC-01','ahmad',1000,0),('ACC-02','sara',1000,0),('ACC-03','ali',1000,0)")
        result = subprocess.run([JAVA, "-cp", str(driver), "org.h2.tools.Shell", "-url",
                                 "jdbc:h2:file:./data/bank", "-user", "sa", "-password", "", "-sql", sql],
                                cwd=directory, capture_output=True, text=True, check=True)
        assert "Error" not in result.stdout, result.stdout
        with server("lab-challenge", directory, "/accounts") as base:
            response = request(base, "/transfers", "POST",
                               {"from": "ACC-01", "to": "ACC-02", "amount": 100}, expected=201)
            assert response["fromBalance"] == 900 and response["toBalance"] == 1100
        with server("lab-challenge", directory, "/accounts", "--spring.profiles.active=bonus") as base:
            assert request(base, "/accounts/ACC-01")["balance"] == 900
            assert request(base, "/accounts/ACC-02")["balance"] == 1100
            response = request(base, "/transfers", "POST",
                               {"from": "ACC-02", "to": "ACC-01", "amount": 100}, expected=201)
            assert response["fromBalance"] == 1000 and response["toBalance"] == 1000
        print("PASS Challenge: packaged server, SQL setup, persistence after restart and bonus profile")


if __name__ == "__main__":
    main()
