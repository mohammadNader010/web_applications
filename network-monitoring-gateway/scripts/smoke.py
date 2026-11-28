#!/usr/bin/env python3
"""Verify packaged entry points and shell scripts from outside the project directory."""
import os
from pathlib import Path
import subprocess

scripts = Path(__file__).resolve().parent
for mode in ('platform', 'virtual', 'nio'):
    gateway = subprocess.Popen([str(scripts / 'gateway.sh'), mode, '--port', '0'], cwd='/tmp',
                               text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT)
    try:
        first = gateway.stdout.readline()
        assert first.startswith('event=listening '), first
        port = first.split('port=')[1].split()[0]
        simulation = subprocess.run([str(scripts / 'simulator.sh'), '--port', port, '--devices', '3',
                                     '--duration-ms', '400', '--heartbeat-ms', '50', '--metrics-ms', '50'],
                                    cwd='/tmp', capture_output=True, text=True, timeout=15, check=True)
        assert 'registrations=3' in simulation.stdout, simulation.stdout
        assert 'connectionFailures=0' in simulation.stdout, simulation.stdout + simulation.stderr
        out, _ = gateway.communicate('devices\nstats\nquit\n', timeout=10)
        assert 'accepted=3' in out and 'errors=0' in out and 'Gateway stopped' in out, out
        assert gateway.returncode == 0
        print(f'{mode}: packaged scripts, simulator, CLI, quit PASS')
    finally:
        if gateway.poll() is None:
            gateway.terminate()
            gateway.wait(timeout=10)
print('All script smoke tests passed.')
