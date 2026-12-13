"""Capture Cat's native UI using the synthetic activity in the privacy-audit APK."""

import argparse
from pathlib import Path
import subprocess
import time

from privacy_audit import adb_path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="ADB serial of the screenshot device")
    parser.add_argument("--output", type=Path, default=Path("docs/screenshots"))
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    command = [adb_path(), "-s", args.serial]
    activity = "dev.cat.browser.audit/dev.cat.browser.ShowcaseActivity"

    def adb(*arguments):
        return subprocess.check_output([*command, *arguments], timeout=30)

    def capture(name, scene, dark, solid=False, russian=False, fallback=False):
        start = adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", activity,
                    "--es", "scene", scene, "--ez", "dark", str(dark).lower(),
                    "--ez", "solid", str(solid).lower(), "--ez", "russian", str(russian).lower(),
                    "--ez", "fallback", str(fallback).lower())
        if b"Status: ok" not in start:
            raise RuntimeError(start.decode())
        time.sleep(1.0)
        png = adb("exec-out", "screencap", "-p")
        if not png.startswith(b"\x89PNG\r\n\x1a\n"):
            raise RuntimeError(f"No PNG from the device for {name}")
        (args.output / f"{name}.png").write_bytes(png)

    keys = ("accelerometer_rotation", "user_rotation")
    rotation = {key: adb("shell", "settings", "get", "system", key).decode().strip() for key in keys}
    try:
        adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
        adb("shell", "settings", "put", "system", "user_rotation", "0")
        capture("new-tab-light", "new", False)
        capture("new-tab-dark", "new", True)
        capture("new-tab-dark-solid", "new", True, solid=True)
        capture("new-tab-dark-fallback", "new", True, fallback=True)
        capture("settings-dark", "settings", True)
        capture("search-engines", "search", True)
        capture("settings-russian", "settings", True, russian=True)
        capture("appearance-russian", "appearance", True, russian=True)
        capture("privacy-settings", "privacy", True)
        capture("browser-menu", "menu", False)
        adb("shell", "settings", "put", "system", "user_rotation", "1")
        capture("tabs-landscape", "tabs", True)
    finally:
        for key, value in rotation.items():
            if value == "null":
                adb("shell", "settings", "delete", "system", key)
            else:
                adb("shell", "settings", "put", "system", key, value)


if __name__ == "__main__":
    main()
