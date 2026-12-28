"""Install a signed Colossus universal APK with the matching embedded Android profile."""
import argparse
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile


def metadata(apk, sdk):
    if sdk < 28:
        return None
    with zipfile.ZipFile(apk) as archive:
        found = []
        for entry in archive.infolist():
            match = re.fullmatch(r"assets/colossus-profiles/([0-9]+)-([0-9]+)\.dm", entry.filename)
            if match and 28 <= int(match[1]) <= sdk <= int(match[2]):
                found.append(entry)
        if len(found) != 1 or not 0 < found[0].file_size <= 2_097_152:
            return None
        return archive.read(found[0])


def install(apk, serial):
    adb = ["adb", "-s", serial] if serial else ["adb"]
    version = subprocess.check_output(adb + ["shell", "getprop", "ro.build.version.sdk"], text=True)
    sdk = int(version.strip())
    dm = metadata(apk, sdk)
    if dm is None:
        print(f"API {sdk} · standard APK installation with first-launch profile support", flush=True)
        subprocess.run(adb + ["install", "-r", str(apk)], check=True)
        return
    with tempfile.TemporaryDirectory(prefix="colossus-") as temp:
        package = Path(temp) / "base.apk"
        shutil.copyfile(apk, package)
        profile = package.with_suffix(".dm")
        profile.write_bytes(dm)
        print(f"API {sdk} · staging the APK with its matching dex metadata", flush=True)
        subprocess.run(adb + ["install-multiple", "-r", str(package), str(profile)], check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("-s", "--serial", help="ADB device serial if several devices are connected")
    args = parser.parse_args()
    install(args.apk, args.serial)
