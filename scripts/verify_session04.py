#!/usr/bin/env python3
"""Real TCP checks. Default: lecture load (50/60s), probe (200), SLOW 3000/10000.
--quick shortens baseline hold/sleeps; async checks always use 3000/5000ms.
Does not modify reports; redirect output to retain measurements. Requires built labs.
"""
import argparse
import contextlib
import os
from pathlib import Path
import re
import shutil
import socket
import struct
import subprocess
import tempfile
import threading
import time

ROOT = Path(__file__).resolve().parent.parent
LAB1 = ROOT / 'session04-java-nio/lab01-nio-server/build'
LAB2 = ROOT / 'session04-java-nio/lab02-freeze-the-loop/build'


def record(message):
    print(message, flush=True)


@contextlib.contextmanager
def server():
    # The lecture defaults to 6000; tests use an isolated ephemeral port.
    with socket.socket() as reservation:
        reservation.bind(('127.0.0.1', 0))
        port = reservation.getsockname()[1]
    with tempfile.TemporaryFile(mode='w+', encoding='utf-8') as log:
        proc = subprocess.Popen(['java', '-cp', str(LAB1), 'NioKvServer', str(port)],
                                stdout=log, stderr=subprocess.STDOUT)
        def contents():
            return os.pread(log.fileno(), os.fstat(log.fileno()).st_size, 0).decode()
        try:
            wait_for(lambda: 'Event loop thread: main' in contents(), proc=proc)
            yield port, proc, contents
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)
            record('Server process terminated; test sockets released.')


def wait_for(predicate, seconds=10, proc=None):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        if predicate():
            return
        if proc is not None and proc.poll() is not None:
            raise AssertionError(f'Child exited early: {proc.returncode}')
        time.sleep(0.02)
    raise AssertionError('Timed out waiting for observable event')


def connect(port):
    sock = socket.create_connection(('127.0.0.1', port), timeout=5)
    sock.settimeout(30)
    sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    return sock


class Client:
    def __init__(self, port):
        self.socket = connect(port)
        self.reader = self.socket.makefile('rb')

    def send(self, text):
        self.socket.sendall((text + '\n').encode())

    def read(self):
        data = self.reader.readline()
        assert data, 'Unexpected EOF'
        return data.decode().rstrip('\n')

    def request(self, text):
        self.send(text)
        return self.read()

    def close(self):
        self.reader.close()
        self.socket.close()

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.close()


def run_java(main, *args, timeout=45, input_text=None):
    cp = os.pathsep.join((str(LAB1), str(LAB2)))
    result = subprocess.run(['java', '-cp', cp, main, *map(str, args)],
                            input=input_text, capture_output=True, text=True, timeout=timeout)
    assert result.returncode == 0, result.stdout + result.stderr
    record(result.stdout.strip())
    return result.stdout


def protocol(port, proc, logs):
    with Client(port) as c:
        assert c.request('SET name=Ali') == 'OK Stored'
        assert c.request('GET name') == 'OK Ali'
        assert c.request('GET absent') == 'NOT_FOUND'
        for command in ('BOGUS', 'SET missing-equals', 'SET =bad', 'SET',
                        'SLOW -1', 'SLOW nope', 'SLOW 1.5', 'SLOW 9223372036854775808'):
            assert c.request(command).startswith('ERROR'), command
        assert c.request('SLOW 0') == 'OK Slept 0 ms'
        assert c.request('SET empty=') == 'OK Stored'
        assert c.request('GET empty') == 'OK '
        c.socket.sendall(b'SET pipeline=one=two\nGET pipeline\nGET absent\n')
        assert [c.read() for _ in range(3)] == ['OK Stored', 'OK one=two', 'NOT_FOUND']
        # Cut in the middle of every UTF-8 character as well as across the command.
        for byte in 'SET اسم=قيمة🙂\n'.encode():
            c.socket.sendall(bytes([byte]))
            time.sleep(0.001)
        assert c.read() == 'OK Stored'
        assert c.request('GET اسم') == 'OK قيمة🙂'
        c.socket.sendall(b'GET na')
        c.socket.settimeout(0.15)
        try:
            c.socket.recv(1)
            raise AssertionError('Partial command produced a premature reply')
        except socket.timeout:
            pass
        c.socket.settimeout(30)
        c.socket.sendall(b'me\n\r\nGET name\r\n')
        assert c.read() == 'OK Ali'
        assert c.read() == 'OK Ali'
        # Exactly 1024 bytes including LF is valid, but 1024 without LF is too long.
        assert c.request('SET edge=' + 'x' * (1023 - len('SET edge='))) == 'OK Stored'
    with Client(port) as c:
        c.socket.sendall(b'x' * 1024)
        assert c.read() == 'ERROR Line too long'
        assert c.reader.read(1) == b''
    with Client(port) as c:
        c.socket.sendall(b'GET na')
        c.socket.shutdown(socket.SHUT_WR)
        assert c.reader.read(1) == b''
    with connect(port) as reset:
        reset.sendall(b'GET name\n')
        reset.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack('ii', 1, 0))
    with Client(port) as c:
        assert c.request('GET name') == 'OK Ali'
        c.send('GET name')
        c.socket.shutdown(socket.SHUT_WR)
        assert c.read() == 'OK Ali'
        assert c.reader.read(1) == b''
    out = run_java('NioClient', 'localhost', port,
                   input_text='SET cli=قيمة\nGET cli\nQUIT\n')
    assert 'OK Stored' in out and 'OK قيمة' in out and 'Bye' in out
    record('PASS: startup, SET/GET, validation, pipelining, fragmented UTF-8, line boundaries, FIN/RST, CLI and recovery')

    before = logs().count('[main] CLOSE')
    with contextlib.ExitStack() as stack:
        idle = [stack.enter_context(connect(port)) for _ in range(50)]
        with Client(port) as c:
            assert c.request('GET name') == 'OK Ali'
        # Observe the JVM: only main handles connections, and waits inside the Selector.
        jcmd = shutil.which('jcmd')
        assert jcmd, 'JDK jcmd required for thread verification'
        dump = subprocess.check_output([jcmd, str(proc.pid), 'Thread.print'], text=True, timeout=15)
        main = dump.split('"main"', 1)[1].split('\n\n', 1)[0]
        assert 'Selector' in main and 'NioKvServer.main' in main, main
        assert not re.search(r'^"(?:pool-|ForkJoinPool-|VirtualThread)', dump, re.M), dump
        record('PASS: 50 simultaneous idle sockets; unrelated GET succeeds; jcmd shows main in Selector and no worker pool')
    wait_for(lambda: logs().count('[main] CLOSE') >= before + 51)
    assert all(line.startswith('[main]') for line in logs().splitlines()), logs()
    record('PASS: server observed closure of 50 idle sockets; all application log events ran on main')


def backpressure(port, logs):
    # Amplify small GETs into >8 MiB of replies while the reader pauses. This fills
    # the TCP send buffer and exercises real partial/zero writes, not a mocked API.
    with Client(port) as setup:
        value = 'v' * 950
        assert setup.request('SET large=' + value) == 'OK Stored'
    with Client(port) as c:
        c.socket.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 65536)
        c.socket.sendall(b'GET large\n' * 12000)
        wait_for(lambda: 'WRITE pending=' in logs())
        with Client(port) as other:
            assert other.request('GET name') == 'OK Ali'
        for _ in range(12000):
            assert c.read() == 'OK ' + value
        assert c.request('GET name') == 'OK Ali'
    record('PASS: real partial-write/backpressure path observed; 12000 large replies intact and ordered; another client remains responsive')


def experiments(port, proc, logs, quick):
    hold = 1 if quick else 60
    output = run_java('NioLoadTest', 50, hold, 'localhost', port, timeout=hold + 40)
    assert 'OK: 50 | FAILED: 0' in output
    record(f'PASS: virtual-thread load generator, 50 clients held for {hold}s')
    requests = 12 if quick else 200
    cp = os.pathsep.join((str(LAB1), str(LAB2)))
    probe = subprocess.Popen(['java', '-cp', cp, 'LatencyProbe', str(requests), 'localhost', str(port)],
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    output_lines = []
    def drain():
        for line in probe.stdout:
            output_lines.append(line.rstrip())
            record(line.rstrip())
    thread = threading.Thread(target=drain, daemon=True)
    thread.start()
    try:
        wait_for(lambda: len(output_lines) >= 2, proc=probe)
        slow_values = (700, 1200) if quick else (3000, 10000)
        measurements = []
        with Client(port) as slow, Client(port) as observer:
            for ms in slow_values:
                start = time.perf_counter()
                assert observer.request('GET name') == 'OK Ali'
                baseline = (time.perf_counter() - start) * 1000
                marker = logs().count(f'SLOW begin {ms} ms')
                slow.send(f'SLOW {ms}')
                wait_for(lambda: logs().count(f'SLOW begin {ms} ms') > marker, proc=proc)
                start = time.perf_counter()
                if ms == slow_values[1]:
                    output = run_java('NioLoadTest', 50, 1, 'localhost', port, timeout=40)
                    assert 'OK: 50 | FAILED: 0' in output
                else:
                    assert observer.request('GET name') == 'OK Ali'
                blocked = (time.perf_counter() - start) * 1000
                assert slow.read() == f'OK Slept {ms} ms'
                # Broad relative bound: detect accidental offloading, tolerate scheduling noise.
                assert blocked >= ms * 0.5, (ms, blocked)
                start = time.perf_counter()
                assert observer.request('GET name') == 'OK Ali'
                recovery = (time.perf_counter() - start) * 1000
                measurements.append((ms, baseline, blocked, recovery))
        probe.wait(timeout=requests * 0.25 + 30)
        thread.join(timeout=3)
        assert probe.returncode == 0, '\n'.join(output_lines)
        assert len([line for line in output_lines if line.startswith('[PROBE]')]) == requests
        assert any('FROZEN' in line for line in output_lines)
        for ms, baseline, blocked, recovery in measurements:
            record(f'MEASURE: SLOW {ms}: baseline GET={baseline:.3f}ms; '
                   f'{"GET" if ms == slow_values[0] else "50-client load incl. 1s hold"} during block={blocked:.3f}ms; '
                   f'recovery GET={recovery:.3f}ms')
        record('PASS: real LatencyProbe, SLOW blocks unrelated GET/load, serial handlers and recovery')
    finally:
        if probe.poll() is None:
            probe.terminate()
            try:
                probe.wait(timeout=5)
            except subprocess.TimeoutExpired:
                probe.kill()
                probe.wait(timeout=5)
        thread.join(timeout=2)
        probe.stdout.close()


def async_challenge(port, proc, logs):
    with Client(port) as c:
        for command in ('SLOW_ASYNC', 'SLOW_ASYNC abc', 'SLOW_ASYNC 1.5',
                        'SLOW_ASYNC 9223372036854775808'):
            assert c.request(command) == 'ERROR Format: SLOW_ASYNC ms', command
        assert c.request('SLOW_ASYNC -1') == 'ERROR SLOW_ASYNC duration must be non-negative'
        assert c.request('SLOW_ASYNC 0') == 'OK Slept 0 ms (async)'
        # One TCP batch must retain response order and buffered commands after sleep.
        c.send('SET ordered=before\nSLOW_ASYNC 100\nGET ordered\n'
               'SLOW_ASYNC 0\nSET ordered=after\nGET ordered')
        assert [c.read() for _ in range(6)] == [
            'OK Stored', 'OK Slept 100 ms (async)', 'OK before',
            'OK Slept 0 ms (async)', 'OK Stored', 'OK after']
        # A partial UTF-8 line following async must survive the pause/compact cycle.
        data = 'SLOW_ASYNC 100\nSET اسم=قيمة🙂\n'.encode()
        c.socket.sendall(data[:-3])
        assert c.read() == 'OK Slept 100 ms (async)'
        c.socket.sendall(data[-3:])
        assert c.read() == 'OK Stored'
        assert c.request('GET اسم') == 'OK قيمة🙂'
    record('PASS: SLOW_ASYNC validation, zero duration, ordered pipelines and fragmented UTF-8')

    cp = os.pathsep.join((str(LAB1), str(LAB2)))
    probe = subprocess.Popen(['java', '-cp', cp, 'LatencyProbe', '20', 'localhost', str(port)],
                             stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    try:
        with Client(port) as slow, Client(port) as observer:
            marker = logs().count('SLOW_ASYNC begin 3000 ms')
            start = time.perf_counter()
            slow.send('SLOW_ASYNC 3000')
            wait_for(lambda: logs().count('SLOW_ASYNC begin 3000 ms') > marker, proc=proc)
            elapsed = []
            for _ in range(10):
                before = time.perf_counter()
                assert observer.request('GET name') == 'OK Ali'
                elapsed.append((time.perf_counter() - before) * 1000)
                time.sleep(0.05)
            assert max(elapsed) < 500, elapsed
            dump = subprocess.check_output([shutil.which('jcmd'), str(proc.pid), 'Thread.print'],
                                           text=True, timeout=15)
            main = dump.split('"main"', 1)[1].split('\n\n', 1)[0]
            assert 'Selector' in main and 'Thread.sleep' not in main, main
            assert re.search(r'^"pool-.*', dump, re.M), dump
            assert slow.read() == 'OK Slept 3000 ms (async)'
            duration = (time.perf_counter() - start) * 1000
            assert duration >= 2900, duration
            record(f'MEASURE: SLOW_ASYNC 3000 response={duration:.3f}ms; '
                   f'max unrelated GET={max(elapsed):.3f}ms; main waits in Selector')
        output, _ = probe.communicate(timeout=15)
        assert probe.returncode == 0, output
        assert output.count('[PROBE]') == 20, output
        assert 'FROZEN' not in output, output
        record(output.strip())
    finally:
        if probe.poll() is None:
            probe.terminate()
            probe.wait(timeout=5)
        probe.stdout.close()

    with Client(port) as slow:
        marker = logs().count('SLOW_ASYNC begin 5000 ms')
        slow.send('SLOW_ASYNC 5000')
        wait_for(lambda: logs().count('SLOW_ASYNC begin 5000 ms') > marker, proc=proc)
        output = run_java('NioLoadTest', 50, 1, 'localhost', port)
        assert 'OK: 50 | FAILED: 0' in output
        answered = float(re.search(r'50 clients answered in ([0-9.]+) ms', output).group(1))
        assert answered < 1000, output
        assert slow.read() == 'OK Slept 5000 ms (async)'
    record('PASS: SLOW_ASYNC 5000 with 50 clients answering in under one second')

    # Overlapping workers and a peer reset must not corrupt replies or stop main.
    with contextlib.ExitStack() as stack:
        clients = [stack.enter_context(Client(port)) for _ in range(4)]
        start = time.perf_counter()
        for c in clients:
            c.send('SLOW_ASYNC 300')
        for c in clients:
            assert c.read() == 'OK Slept 300 ms (async)'
        assert time.perf_counter() - start < 1.0
    marker = logs().count('SLOW_ASYNC begin 100 ms')
    with connect(port) as reset:
        reset.sendall(b'SLOW_ASYNC 100\n')
        wait_for(lambda: logs().count('SLOW_ASYNC begin 100 ms') > marker, proc=proc)
        reset.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack('ii', 1, 0))
    wait_for(lambda: 'Async client error:' in logs(), proc=proc)
    with Client(port) as c:
        assert c.request('GET name') == 'OK Ali'
        assert c.request('SLOW_ASYNC 0') == 'OK Slept 0 ms (async)'
    assert proc.poll() is None
    record('PASS: concurrent async workers, disconnected client and subsequent server recovery')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--quick', action='store_true')
    args = parser.parse_args()
    record(subprocess.check_output(['java', '-version'], stderr=subprocess.STDOUT, text=True).strip())
    record('Mode: ' + ('QUICK (shortened experiments)' if args.quick else 'FULL lecture experiments'))
    with server() as (port, proc, logs):
        record(f'PASS: server startup on isolated port {port}')
        protocol(port, proc, logs)
        backpressure(port, logs)
        experiments(port, proc, logs, args.quick)
        async_challenge(port, proc, logs)
        assert proc.poll() is None
    record('PASS: all Session 04 checks')


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        record(f'FAIL: {type(error).__name__}: {error}')
        raise
