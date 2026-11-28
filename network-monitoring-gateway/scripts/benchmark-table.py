#!/usr/bin/env python3
"""Render captured data only: no synthetic or hard-coded benchmark numbers."""
import json
import sys
from pathlib import Path
rows = [json.loads(line) for line in Path(sys.argv[1]).read_text().splitlines() if line.strip()]
print('| Model | Devices | Connected / failed attempts | msg/s | p50 / p95 / p99 ms | CPU % of one core | Heap / RSS MiB | App platform / virtual tasks | Disconnect / errors |')
print('|---|---:|---:|---:|---:|---:|---:|---:|---:|')
for r in rows:
    if r.get('kind') == 'environment':
        continue
    print(f"| {r['mode']} | {r['requestedDevices']} | {r['successfulConnections']} / {r['failedConnections']} | {r['messagesPerSecond']:.1f} | {r['p50Ms']:.2f} / {r['p95Ms']:.2f} / {r['p99Ms']:.2f} | {r['cpuPercentOneCore']:.1f} | {r['peakSampledHeapMiB']:.1f} / {r['peakSampledRssMiB']:.1f} | {r['peakApplicationPlatformThreads']} / {r['virtualConnectionTasks']} | {r['disconnections']} / {r['protocolErrors']} |")
