#!/usr/bin/env python3
"""Challenge checks against the actual Java server on localhost:6000. Run after building."""
from datetime import datetime, timezone
import socket
import statistics
import struct
import subprocess
import time

from verify_session3 import ROOT, connect, request, run, server, wait_for

BUSY_TEXT = 'Server Overloaded - Please Retry'
results = []


def record(text):
    print(text, flush=True)
    results.append(text)


def read_reply(sock, request_id):
    def exact(count):
        data = b''
        while len(data) < count:
            chunk = sock.recv(count - len(data))
            assert chunk, 'Unexpected EOF'
            data += chunk
        return data
    kind, returned_id, length = struct.unpack('>Bii', exact(9))
    assert returned_id == request_id and 0 <= length <= 1024 * 1024
    return kind, exact(length).decode()


def main():
    with socket.socket() as probe:
        probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        probe.bind(('127.0.0.1', 6000))
    record(subprocess.check_output(['java', '-version'], stderr=subprocess.STDOUT, text=True).strip())
    with server('VirtualKvServer', 'challenge') as (proc, log):
        with connect() as sock:
            assert request(sock, 1, 'اسم=قيمة') == (0x10, '')
            assert request(sock, 2, 'اسم') == (0x10, 'قيمة')
            assert request(sock, 3, 'اسم') == (0x10, '')
            assert request(sock, 2, 'اسم') == (0x11, '')
            assert request(sock, 4)[0] == 0x10
            assert request(sock, 1, '=invalid')[0] == 0x12
            assert request(sock, 0x7f)[0] == 0x12
        record('PASS: normal SET/GET/DEL/STATS, UTF-8, requestId and validation unchanged')
        wait_for(log, lambda text: 'active=0 ' in text.splitlines()[-1])
        record(run('AdmissionCheck', '300', '6000', '50'))
        wait_for(log, lambda text: 'active=0 ' in text.splitlines()[-1])
        held = []
        try:
            for _ in range(50):
                sock = connect()
                held.append(sock)
                assert request(sock, 2)[0] == 0x11
            latencies = []
            for i in range(50):
                start = time.perf_counter_ns()
                with connect() as sock:
                    assert request(sock, 2, request_id=1000 + i) == (0x13, BUSY_TEXT)
                    latencies.append((time.perf_counter_ns() - start) / 1e6)
                    assert sock.recv(1) == b'', 'Expected orderly EOF after BUSY'
            record('PASS: 50/50 overflow requests received exact BUSY payload and matching id, then EOF; no reset')
            record(f'BUSY connect+request+response latency (50 samples): min={min(latencies):.3f} ms, '
                   f'median={statistics.median(latencies):.3f} ms, max={max(latencies):.3f} ms; '
                   f'under 5 ms={sum(value < 5 for value in latencies)}/50')
            # Deliver a larger frame in pieces, exercising the read-before-close rejection path.
            body = b'x' * 65536
            with connect() as sock:
                data = struct.pack('>Bii', 1, 77, len(body)) + body
                for offset in range(0, len(data), 1024):
                    sock.sendall(data[offset:offset + 1024])
                assert read_reply(sock, 77) == (0x13, BUSY_TEXT)
                assert sock.recv(1) == b''
            record('PASS: fragmented 64 KiB overflow frame fully read before BUSY and normal EOF')
            assert run('KvClient', 'GET', 'probe') == 'BUSY ' + BUSY_TEXT
            record('PASS: existing KvClient displays BUSY correctly')
        finally:
            for sock in held:
                sock.close()
        wait_for(log, lambda text: 'active=0 ' in text.splitlines()[-1])
        # Abnormal client exits must release admission permits as well.
        for length in (-1, 1024 * 1024 + 1):
            with connect() as sock:
                sock.sendall(struct.pack('>Bii', 1, 91, length))
                assert sock.recv(1) == b''
        with connect() as sock:
            sock.sendall(struct.pack('>Bii', 1, 92, 5) + b'a')
            sock.shutdown(socket.SHUT_WR)
            assert sock.recv(1) == b''
        with connect() as sock:
            sock.settimeout(18)
            start = time.monotonic()
            assert sock.recv(1) == b''
            record(f'PASS: silent admitted client closed after read timeout ({time.monotonic() - start:.2f} s)')
        wait_for(log, lambda text: 'active=0 ' in text.splitlines()[-1])
        record(run('AdmissionCheck', '300', '6000', '50'))
        record('PASS: all 50 permits available again after disconnect, invalid length, truncated frame and timeout')
        with connect() as sock:
            assert request(sock, 2)[0] == 0x11
            proc.terminate()
            proc.wait(timeout=8)
            assert sock.recv(1) == b''
        record('PASS: graceful shutdown closes remaining client without forced process kill')
    record('All challenge functional checks passed. The 5 ms target is reported from measurements, not guaranteed.')
    (ROOT / 'SESSION3_CHALLENGE_RESULTS.md').write_text(
        '# نتائج تحدي Session 3 الفعلية\n\nUTC: ' + datetime.now(timezone.utc).isoformat()
        + '\n\nالبيئة: Linux وJDK 21، والاتصال localhost:6000. قياس زمن BUSY يشمل فتح TCP وإرسال الطلب وقراءة الرد، '
        + 'ولا يشمل بدء عملية JVM. لم يُستخدم التقاط حزم؛ وصول EOF بعد الرد تحقق من الإغلاق الطبيعي كما يراه العميل.\n\n```text\n'
        + '\n\n'.join(results) + '\n```\n', encoding='utf-8')


if __name__ == '__main__':
    main()
