#!/usr/bin/env python3
"""Run on a connected, authorized Android test device. No root or network needed."""
import argparse
import datetime
import json
import subprocess
import time
from pathlib import Path

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--serial", help="ADB device serial")
    p.add_argument("--launches", type=int, default=0, help="Cold starts; force-stops NEXUS before each start (interrupts playback)")
    p.add_argument("--samples", type=int, default=5)
    p.add_argument("--interval", type=float, default=5)
    p.add_argument("--output", default="nexus-benchmark.json")
    a = p.parse_args()
    if not 0 <= a.launches <= 20 or not 1 <= a.samples <= 360 or not 1 <= a.interval <= 600:
        p.error("Use launches 0–20, samples 1–360, interval 1–600 seconds")
    adb = ["adb"] + (["-s", a.serial] if a.serial else [])
    def run(*args):
        result = subprocess.run(adb + list(args), capture_output=True, text=True, timeout=60)
        return {"exit": result.returncode, "stdout": result.stdout, "stderr": result.stderr}
    pkg = "com.nexus.audio"
    report = {"started_utc": datetime.datetime.now(datetime.timezone.utc).isoformat(), "device": run("shell","getprop","ro.product.model"), "android": run("shell","getprop","ro.build.version.release"), "launches": [], "samples": []}
    for _ in range(a.launches):
        stop = run("shell","am","force-stop",pkg)
        start = run("shell","am","start","-W","-n",pkg+"/.MainActivity")
        report["launches"].append({"stop":stop,"start":start})
        time.sleep(2)
    for i in range(a.samples):
        report["samples"].append({"utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"memory":run("shell","dumpsys","meminfo",pkg),"battery":run("shell","dumpsys","battery"),"thermal":run("shell","dumpsys","thermalservice")})
        if i+1<a.samples: time.sleep(a.interval)
    Path(a.output).write_text(json.dumps(report,indent=2),encoding="utf-8")
    print("Saved",a.output,"; record DSP ratio and underrun deltas from in-app diagnostics separately.")
if __name__=="__main__":
    main()
