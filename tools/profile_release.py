"""Profile Cat's signed release on an Android test device using gfxinfo and FrameTimeline."""

import argparse
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

from privacy_audit import adb_path, wait_for


PACKAGE = "dev.cat.browser"


class Device:
    def __init__(self, serial, package):
        self.command = [adb_path(), "-s", serial]
        self.package = package

    def adb(self, *args):
        return subprocess.check_output([*self.command, *args], encoding="utf-8", timeout=30).strip()

    def bounds(self, label):
        filename = "/data/local/tmp/cat-profile.xml"

        def find():
            if filename not in self.adb("shell", "uiautomator", "dump", filename):
                return None
            try:
                root = ET.fromstring(self.adb("shell", "cat", filename))
            finally:
                self.adb("shell", "rm", filename)
            for node in root.iter("node"):
                if node.get("package") == self.package and label in (node.get("content-desc"), node.get("text")):
                    return tuple(map(int, re.findall(r"\d+", node.get("bounds", ""))))
            return None

        return wait_for(label, find, timeout=30)

    def point(self, label):
        left, top, right, bottom = self.bounds(label)
        return str((left + right) // 2), str((top + bottom) // 2)

    def tap(self, label):
        self.adb("shell", "input", "tap", *self.point(label))

    def navigate(self, url, title):
        self.tap("HTTPS address")
        self.adb("shell", "input", "text", url)
        self.tap("Open address")
        self.bounds(f"Tab: {title}")


def record(device, output, label, workload, trace):
    remote = f"/data/misc/perfetto-traces/cat-{label}.perfetto-trace"
    process = None
    try:
        if trace:
            config = b"""
                buffers: { size_kb: 16384 fill_policy: RING_BUFFER }
                data_sources: { config: { name: "android.surfaceflinger.frametimeline" } }
                data_sources: { config: { name: "linux.process_stats"
                    process_stats_config: { scan_all_processes_on_start: true } } }
                data_sources: { config: { name: "linux.ftrace" ftrace_config: {
                    atrace_categories: "gfx"
                    atrace_categories: "view"
                    atrace_categories: "wm"
                } } }
                duration_ms: 16000
            """
            process = subprocess.Popen([*device.command, "shell", "perfetto", "--txt", "-c", "-", "-o", remote],
                                       stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            process.stdin.write(config)
            process.stdin.close()
            process.stdin = None
            time.sleep(.8)
        device.adb("shell", "dumpsys", "gfxinfo", device.package, "reset")
        workload()
        time.sleep(.45)
        gfx = device.adb("shell", "dumpsys", "gfxinfo", device.package, "framestats")
        (output / f"{label}-framestats.txt").write_text(gfx, encoding="utf-8")
        print(label, flush=True)
        lines = (line.strip() for line in gfx.splitlines() if
                 line.strip().startswith(("Total frames rendered", "Janky frames:", "50th percentile", "95th percentile")))
        for line in dict.fromkeys(lines):
            print(line, flush=True)
        if process:
            logs, _ = process.communicate(timeout=25)
            if process.returncode:
                raise RuntimeError(logs.decode(errors="replace"))
            device.adb("pull", remote, str(output / f"{label}.perfetto-trace"))
    finally:
        if process and process.poll() is None:
            process.terminate()
        if trace:
            device.adb("shell", "rm", "-f", remote)


def profile(device, output, trace):
    device.adb("shell", "am", "force-stop", device.package)
    startup = device.adb("shell", "am", "start", "-W", "-n", f"{device.package}/dev.cat.browser.MainActivity")
    (output / "cold-start.txt").write_text(startup, encoding="utf-8")
    (output / "display.txt").write_text(device.adb("shell", "dumpsys", "display"), encoding="utf-8")
    device.navigate("https://example.org/", "Example Domain")
    device.tap("New tab")
    device.navigate("https://www.iana.org/help/example-domains", "Example Domains")
    tabs = [device.point(f"Tab: {title}") for title in ("Example Domain", "Example Domains")]
    add = device.point("New tab")
    address = device.point("HTTPS address")

    def switches():
        for _ in range(12):
            for point in tabs:
                device.adb("shell", "input", "tap", *point)
                time.sleep(.2)

    def ime():
        for _ in range(7):
            device.adb("shell", "input", "tap", *address)
            time.sleep(.5)
            device.adb("shell", "input", "keyevent", "KEYCODE_BACK")
            time.sleep(.42)

    def strip():
        for _ in range(4):
            device.adb("shell", "input", "tap", *add)
            time.sleep(.3)
        left, right = str(int(add[0]) // 9), str(round(int(add[0]) * .78))
        for _ in range(3):
            for start, end in ((right, left), (left, right)):
                device.adb("shell", "input", "swipe", start, add[1], end, add[1], "270")

    record(device, output, "switches", switches, trace)
    record(device, output, "ime", ime, trace)
    record(device, output, "strip", strip, trace)
    mem = device.adb("shell", "dumpsys", "meminfo", device.package)
    (output / "meminfo.txt").write_text(mem, encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="ADB serial of a test device with the English release installed")
    parser.add_argument("--package", default=PACKAGE, help="Use a side-by-side release package")
    parser.add_argument("--output", type=Path, default=Path("app/build/cat-release-profile"))
    parser.add_argument("--trace", action="store_true", help="Capture local Perfetto FrameTimeline traces")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    device = Device(args.serial, args.package)
    device.adb("shell", "wm", "dismiss-keyguard")
    settings = {("system", "accelerometer_rotation"): "0", ("system", "user_rotation"): "0",
                ("global", "animator_duration_scale"): "1", ("global", "window_animation_scale"): "1",
                ("global", "transition_animation_scale"): "1"}
    original = {key: device.adb("shell", "settings", "get", *key) for key in settings}
    try:
        for key, value in settings.items():
            device.adb("shell", "settings", "put", *key, value)
        profile(device, args.output, args.trace)
    finally:
        for key, value in original.items():
            if value == "null":
                device.adb("shell", "settings", "delete", *key)
            else:
                device.adb("shell", "settings", "put", *key, value)


if __name__ == "__main__":
    main()
