"""Check the actual native libraries shipped in a Colossus TV APK, using Python 3."""
import argparse
import struct
import zipfile

# ELF class, e_machine. Android supports little-endian variants of these ABIs.
ARCHITECTURES = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183), "x86": (1, 3), "x86_64": (2, 62)}
REQUIRED = {"libffmpegJNI.so", "libandroidx.graphics.path.so", "libdatastore_shared_counter.so"}


def verify(path):
    with zipfile.ZipFile(path) as apk:
        corrupt = apk.testzip()
        if corrupt:
            raise ValueError(f"CRC error in {corrupt}")
        found = {abi: set() for abi in ARCHITECTURES}
        for entry in apk.infolist():
            if not entry.filename.startswith("lib/") or not entry.filename.endswith(".so"):
                continue
            _, abi, name = entry.filename.split("/")
            if abi not in found or name in found[abi]:
                raise ValueError(f"Unexpected or duplicate native library {entry.filename}")
            with apk.open(entry) as binary:
                header = binary.read(64)
            if header[:4] != b"\x7fELF" or header[5] != 1:
                raise ValueError(f"Invalid ELF format in {entry.filename}")
            kind, machine = struct.unpack_from("<HH", header, 16)
            if kind != 3 or (header[4], machine) != ARCHITECTURES[abi]:
                raise ValueError(f"Wrong architecture or file type for {entry.filename}")
            found[abi].add(name)
        expected = REQUIRED.union(*found.values())
        for abi, names in found.items():
            if names != expected:
                raise ValueError(f"{abi} missing {sorted(expected - names)}")
            print(f"{abi} verified {len(names)} native libraries")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    verify(parser.parse_args().apk)
