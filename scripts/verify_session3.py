#!/usr/bin/env python3
"""Integration checks using the real Java programs and localhost:6000; run after build.sh."""
import contextlib
from datetime import datetime, timezone
from pathlib import Path
import re
import socket
import struct
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parent.parent
CP = str(ROOT / 'lab02-concurrent-server/build')
RESULTS = []


def java(*args):
    return ['java', '-cp', CP, *args]


def run(*args):
    result = subprocess.run(java(*args), capture_output=True, text=True, timeout=40)
    assert result.returncode == 0, result.stdout + result.stderr
    return result.stdout.strip()


def record(text):
    print(text, flush=True)
    RESULTS.append(text)


def wait_for(log, predicate, seconds=10):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        log.flush()
        text = Path(log.name).read_text()
        if predicate(text):
            return text
        time.sleep(0.1)
    raise AssertionError('Timed out waiting for log:\n' + text)


@contextlib.contextmanager
def process(command, ready):
    with tempfile.NamedTemporaryFile(mode='w+', encoding='utf-8') as log:
        proc = subprocess.Popen(command, stdout=log, stderr=subprocess.STDOUT, text=True)
        try:
            wait_for(log, ready)
            yield proc, log
        finally:
            if proc.poll() is None:
                proc.terminate()
            try:
                proc.wait(timeout=8)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait()
                raise AssertionError('Process needed a forced kill')
            contents = Path(log.name).read_text()
            assert 'Exception in thread' not in contents, contents


def server(main, *args, options=()):
    return process(['java', *options, '-cp', CP, main, *args], lambda text: '[SERVER] Listening' in text)


def benchmark(expected):
    text = run('KvBenchmark')
    assert f'Successful Reqs : {expected} / 50' in text, text
    return text


def request(sock, kind, body='', request_id=88):
    payload = body.encode()
    sock.sendall(struct.pack('>Bii', kind, request_id, len(payload)) + payload)
    def exact(count):
        data = b''
        while len(data) < count:
            chunk = sock.recv(count - len(data))
            assert chunk, 'Unexpected EOF'
            data += chunk
        return data
    status, returned_id, length = struct.unpack('>Bii', exact(9))
    assert returned_id == request_id and 0 <= length <= 1024 * 1024
    return status, exact(length).decode()


def connect():
    return socket.create_connection(('localhost', 6000), timeout=5)


def load(main, count):
    args = () if main == 'ConcurrentKvServer' else ('plain',)
    with server(main, *args) as (_, server_log):
        if count == 200:
            record(f'{main} baseline:\n' + benchmark(50))
        with process(java('IdleClients', str(count), '60'), lambda text: f'connected={count}' in text) as (_, idle_log):
            served = 8 if main == 'ConcurrentKvServer' else count
            wait_for(idle_log, lambda text: f'served={served} waiting={count - served} ' in text)
            logs = wait_for(server_log, lambda text: f'connected={count} active={served} queued={count - served} ' in text)
            record(f'{main}, {count} persistent clients:\n' + logs.splitlines()[-1])
            record(benchmark(0 if main == 'ConcurrentKvServer' else 50))
            # Keep-alives should prevent 15s idle eviction.
            if main == 'ConcurrentKvServer':
                time.sleep(16)
                assert f'connected={count} served=8 waiting=192 ' in Path(idle_log.name).read_text().splitlines()[-1]
                record('PASS: fixed-pool saturation persists beyond the 15s idle timeout')
    record(f'PASS: {main} and IdleClients terminated without a forced kill')


def main():
    # Do not interfere with an already-running teaching/demo server.
    with socket.socket() as check:
        check.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        check.bind(('127.0.0.1', 6000))
    record(subprocess.check_output(['java', '-version'], stderr=subprocess.STDOUT, text=True).strip())
    load('ConcurrentKvServer', 200)
    load('VirtualKvServer', 200)
    load('VirtualKvServer', 2000)
    carrier = run('CarrierHop')
    observed = {}
    for tid, worker in re.findall(r'VirtualThread\[#(\d+)\].*?@(ForkJoinPool-\d+-worker-\d+)', carrier):
        observed.setdefault(tid, set()).add(worker)
    assert len(observed) == 8, carrier
    hopped = sum(len(workers) > 1 for workers in observed.values())
    record(f'CarrierHop: {len(observed)} virtual threads; {hopped} changed carriers (scheduling-dependent)\n{carrier}')
    latencies = {}
    for mode in ('sync', 'lock'):
        with server('VirtualKvServer', mode, options=('-Djdk.virtualThreadScheduler.parallelism=2',
                    '-Djdk.virtualThreadScheduler.maxPoolSize=2', '-Djdk.tracePinnedThreads=short')) as (_, log):
            output = run('PinningCheck', '4')
            latencies[mode] = float(re.search(r'run : ([\d.]+) ms', output)[1])
            record(f'Pinning mode={mode}:\n{output}')
            if mode == 'sync':
                wait_for(log, lambda text: 'slowRequest' in text)
                record('PASS: JDK pinning trace includes ConcurrentKvServer.slowRequest')
    assert latencies['sync'] > 1000 and latencies['sync'] > latencies['lock'] + 500, latencies
    with server('VirtualKvServer', 'admission') as (proc, log):
        for _ in range(2):
            record(run('AdmissionCheck', '300'))
            wait_for(log, lambda text: 'active=0 ' in text.splitlines()[-1])
        # Hold all permits; KvClient must print BUSY, not connection reset or ERROR.
        held = []
        try:
            for i in range(100):
                sock = connect()
                held.append(sock)
                assert request(sock, 2)[0] == 0x11
            output = run('KvClient', 'GET', 'probe')
            assert output.startswith('BUSY '), output
            record('KvClient at capacity: ' + output)
        finally:
            for sock in held:
                sock.close()
        # Bad frames must not leak permits.
        for length in (-1, 1024 * 1024 + 1):
            with connect() as sock:
                sock.sendall(struct.pack('>Bii', 1, 90, length))
                assert sock.recv(1) == b''
        time.sleep(0.2)
        record(run('AdmissionCheck', '300'))
        # Leave idle admitted sockets open during shutdown, testing forced cleanup after grace.
        with connect() as idle:
            assert request(idle, 2)[0] == 0x11
            proc.terminate()
            proc.wait(timeout=8)
            assert idle.recv(1) == b''
        record('PASS: permits reused after disconnect/invalid frames; shutdown closes idle sockets')
    record('All Session 3 integration checks passed.')
    (ROOT / 'SESSION3_RESULTS.md').write_text(
        '# Session 3: actual integration results\n\nUTC: ' + datetime.now(timezone.utc).isoformat()
        + '\n\nRun: `PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH python3 scripts/verify_session3.py`'
        + '\n\nAll network scenarios use localhost:6000. Timings are measurements, not guarantees.\n\n```text\n'
        + '\n\n'.join(RESULTS) + '\n```\n', encoding='utf-8')


if __name__ == '__main__':
    main()
