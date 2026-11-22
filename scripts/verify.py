#!/usr/bin/env python3
"""Real TCP checks plus the five comparison scenarios from the lecture."""
import contextlib
import concurrent.futures
from pathlib import Path
import queue
import re
import socket
import struct
import subprocess
import threading
import time

ROOT = Path(__file__).resolve().parent.parent
MODULES = [
    ('lab01-sequential-server', 'KvServer'),
    ('lab02-concurrent-server', 'ConcurrentKvServer'),
    ('lab03-live-metrics-challenge', 'LiveMetricsKvServer'),
]

@contextlib.contextmanager
def server(module, main):
    with socket.socket() as probe:
        probe.bind(('127.0.0.1', 0))
        port = probe.getsockname()[1]
    process = subprocess.Popen(['java', '-cp', str(ROOT / module / 'build'), main, str(port)],
                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
    lines = queue.Queue()
    def drain():
        for line in process.stdout:
            lines.put(line.strip())
    reader = threading.Thread(target=drain, daemon=True)
    reader.start()
    try:
        wait_line(lines, lambda line: 'listening' in line.lower())
        yield port, lines
    finally:
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()
        reader.join(timeout=1)
        process.stdout.close()

def wait_line(lines, predicate, seconds=5):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            line = lines.get(timeout=max(0.01, end - time.monotonic()))
        except queue.Empty:
            break
        if predicate(line):
            return line
    raise AssertionError('Expected server log was not received')

def connect(port):
    sock = socket.create_connection(('127.0.0.1', port), timeout=3)
    sock.settimeout(3)
    return sock

def exact(sock, count):
    result = b''
    while len(result) < count:
        data = sock.recv(count - len(result))
        if not data:
            raise EOFError('Truncated response')
        result += data
    return result

def request(sock, kind, body, request_id=17):
    payload = body.encode('utf-8')
    sock.sendall(struct.pack('>Bii', kind, request_id, len(payload)) + payload)
    status, response_id, length = struct.unpack('>Bii', exact(sock, 9))
    assert response_id == request_id
    assert 0 <= length <= 1024 * 1024
    return status, exact(sock, length).decode('utf-8')

def functional(module, main):
    with server(module, main) as (port, lines):
        with connect(port) as sock:
            assert request(sock, 1, 'اسم=قيمة=إضافية') == (0x10, '')
            assert request(sock, 2, 'اسم') == (0x10, 'قيمة=إضافية')
            assert request(sock, 3, 'اسم') == (0x10, '')
            assert request(sock, 2, 'اسم') == (0x11, '')
            assert request(sock, 3, 'اسم') == (0x11, '')
            assert request(sock, 1, '=bad')[0] == 0x12
            assert request(sock, 0x7f, '')[0] == 0x12
        for length in (-1, 1024 * 1024 + 1):
            with connect(port) as sock:
                sock.sendall(struct.pack('>Bii', 1, 19, length))
                assert sock.recv(1) == b'', 'Invalid frame must close connection'
        with connect(port) as sock:
            assert request(sock, 1, 'healthy=yes') == (0x10, '')
        if main == 'LiveMetricsKvServer':
            line = wait_line(lines, lambda line: '[METRICS]' in line and 'active=0 ' in line)
            assert 'requests=6 ' in line and 'errors=4 ' in line, line
            # One idle worker must be released after the configured 15 s read timeout.
            with connect(port):
                line = wait_line(lines, lambda line: 'timeouts=1 ' in line, seconds=18)
                assert 'active=0 ' in line, line
    print('PASS protocol, UTF-8, invalid frames and recovery:', module, flush=True)

challenge_results = []

def stats_checks(module, main):
    with server(module, main) as (port, lines), contextlib.ExitStack() as stack:
        first = stack.enter_context(connect(port))
        counted = 0

        def stats():
            nonlocal counted
            status, body = request(first, 4, '')
            counted += 1
            assert status == 0x10
            match = re.fullmatch(r'active:(\d+),total:(\d+)', body)
            assert match, body
            active, total = map(int, match.groups())
            assert total == counted, (total, counted)
            return active, total

        def await_active(expected, seconds=3):
            end = time.monotonic() + seconds
            while time.monotonic() < end:
                active, total = stats()
                if active == expected:
                    return total
                time.sleep(0.01)
            raise AssertionError(f'activeConnections did not return to {expected}')

        assert stats() == (1, 1)
        second = stack.enter_context(connect(port))
        assert request(second, 4, '') == (0x10, 'active:2,total:2')
        counted += 1
        # Immediate TCP reset, rather than waiting for the idle timeout.
        second.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack('ii', 1, 0))
        second.close()
        await_active(1)
        assert request(first, 4, 'not-empty')[0] == 0x12
        assert request(first, 1, '=bad')[0] == 0x12
        assert request(first, 0x7f, '')[0] == 0x12
        assert stats()[0] == 1  # Rejected commands did not increase totalRequests.
        for length in (-1, 1024 * 1024 + 1):
            with connect(port) as bad:
                bad.sendall(struct.pack('>Bii', 1, 23, length))
                assert bad.recv(1) == b''
            await_active(1)
        with connect(port) as truncated:
            truncated.sendall(b'\x01\x00')
            truncated.shutdown(socket.SHUT_WR)
            assert truncated.recv(1) == b''
        await_active(1)

        def load(client_id):
            with connect(port) as worker:
                for i in range(80):
                    assert request(worker, 2, 'missing', client_id * 1000 + i) == (0x11, '')
        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
            list(pool.map(load, range(6)))
        counted += 480
        await_active(1)
        # Even with all 8 workers occupied, a queued socket isn't counted as active.
        held = [stack.enter_context(connect(port)) for _ in range(7)]
        await_active(8)
        queued = stack.enter_context(connect(port))
        assert stats()[0] == 8
        for sock in held:
            sock.close()
        queued.close()
        await_active(1)

        if main == 'ConcurrentKvServer':
            # Keep first alive while a second silent connection times out.
            silent = stack.enter_context(connect(port))
            await_active(2)
            for _ in range(16):
                time.sleep(1)
                active, _ = stats()
                if active == 1:
                    break
            assert active == 1, 'Idle timeout leaked an active connection'
            silent.close()

        # Verify both CLI paths using actual subprocesses.
        output = subprocess.check_output(
            ['java', '-cp', str(ROOT / module / 'build'), 'KvClient', 'STATS', '127.0.0.1', str(port)],
            text=True, timeout=5)
        counted += 1
        assert re.fullmatch(r'OK active:\d+,total:\d+\s*', output), output
        output = subprocess.check_output(
            ['java', '-cp', str(ROOT / module / 'build'), 'KvClient', '--interactive', '127.0.0.1', str(port)],
            input='STATS\nGET missing\nQUIT\n', text=True, timeout=5)
        counted += 2
        assert 'OK active:' in output and 'NOT_FOUND' in output, output
        await_active(1)
        challenge_results.append(
            f'| {main} | active:1,total:1 | active:2,total:2 | PASS | PASS (480 requests) | PASS |')
    print('PASS STATS: exact format, self-counting, reset/EOF/errors, queued sockets, atomic totals and CLI:',
          module, flush=True)

rows = []
for module, main in MODULES:
    functional(module, main)
    if main != "KvServer":
        stats_checks(module, main)

for index, silent_count in [(0, 0), (0, 1), (1, 0), (1, 1), (1, 8), (2, 1)]:
    module, main = MODULES[index]
    with server(module, main) as (port, lines), contextlib.ExitStack() as stack:
        for _ in range(silent_count):
            stack.enter_context(connect(port))
            if index == 0:
                wait_line(lines, lambda line: line.startswith('Client:'))
            elif index == 1:
                wait_line(lines, lambda line: line.startswith('[CONNECT]'))
        if index == 2 and silent_count:
            wait_line(lines, lambda line: f'active={silent_count} ' in line)
        output = subprocess.check_output(
            ['java', '-cp', str(ROOT / module / 'build'), 'KvBenchmark', '127.0.0.1', str(port)],
            text=True, timeout=12)
        successes = int(re.search(r'Successful Reqs\s*:\s*(\d+)', output)[1])
        expected = 0 if (index == 0 and silent_count) or silent_count == 8 else 50
        assert successes == expected, output
        failures = int(re.search(r'Failed / Timeout\s*:\s*(\d+)', output)[1])
        assert failures == 50 - expected
        elapsed = re.search(r'Total Time Taken\s*:\s*(\d+) ms', output)[1]
        latency = re.search(r'Avg Latency\s*:\s*([\d.,]+) ms', output)
        throughput = re.search(r'Throughput\s*:\s*(\d+)', output)[1]
        rows.append(f'| {main} | {silent_count} | {successes}/50 | {failures}/50 | {elapsed} | {latency[1] if latency else "—"} | {throughput} |')
        print(f'PASS {main}, silent={silent_count}: {successes}/50', flush=True)

version = subprocess.check_output(['java', '-version'], stderr=subprocess.STDOUT, text=True).splitlines()[0]
report = '''# نتائج التشغيل الفعلية

تم بناء الملفات باستخدام `javac --release 21` وتشغيل اختبارات TCP محلياً.
الأرقام قياس واحد على هذا الجهاز وليست ضمان أداء؛ تختلف بين تشغيل وآخر.
بيئة التشغيل: VERSION

| السيرفر | عملاء صامتون | نجح | فشل/انتهت المهلة | المدة ms | متوسط التأخير ms | طلب/ثانية |
|---|---:|---:|---:|---:|---:|---:|
ROWS

نجحت اختبارات SET/GET/DEL وUTF-8 والحفاظ على requestId والطلبات الخاطئة وحدود حجم الإطار واستمرار السيرفر بعد خطأ عميل.
في Lab 03 تم التحقق من عدادات الطلبات والأخطاء وتحرير العامل بعد مهلة القراءة (15 ثانية).
أُغلقت عمليات الاختبار والاتصالات بعدها.
'''.replace('VERSION', version).replace('ROWS', '\n'.join(rows))
(ROOT / 'RESULTS.md').write_text(report)
(ROOT / 'CHALLENGE_RESULTS.md').write_text(
    '# التحقق من تحدي STATS\n\n'
    'اختبارات TCP فعلية على اللابين 02 و03، مع الحفاظ على Frame.java دون تعديل.\n\n'
    '| السيرفر | أول STATS | ثاني عميل دون إغلاق الأول | RST وانخفاض active | عدم ضياع تحديثات | CLI تفاعلي |\n'
    '|---|---|---|---|---|---|\n' + '\n'.join(challenge_results) + '\n\n'
    'نجحت أيضاً حالات رفض STATS بحمولة غير فارغة، واستبعاد الأوامر غير الصالحة من total، '
    'والطول غير المقبول والإطار المقطوع، وعدم احتساب sockets المنتظرة ضمن active، '
    'وإعادة active بعد EOF والإغلاق الطبيعي. تم فحص مهلة القراءة في السيرفرين.\n'
    'كل STATS صالح يحتسب نفسه ضمن total قبل بناء الرد؛ GET/DEL لمفتاح غائب طلبان صالحان.\n')
print('All checks passed. Results saved to RESULTS.md and CHALLENGE_RESULTS.md.', flush=True)
