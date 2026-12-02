#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
APK Disassembler & Analyzer Tool
Author: NfGram Project Utility
Python 3.8+ compatible. Fully cross-platform (Windows / Linux / macOS).

Capabilities:
  - Extracts and analyzes any Android APK (Single / Multi-DEX)
  - Disassembles all DEX bytecode (.dex -> Dalvik Assembly) via Android SDK dexdump
  - Disassembles to Smali (.smali) if baksmali or apktool is available
  - Decompiles to Java (.java) if jadx is available
  - Decodes AndroidManifest.xml (via aapt or built-in binary AXML parser)
  - Quick Search / Grep mode (--find): finds classes, methods, or strings across all DEX files
  - Class inventory and DEX metadata analysis in 100% pure Python without dependencies
"""

import sys
import os
import io
import re
import glob
import shutil
import struct
import zipfile
import argparse
import subprocess
from pathlib import Path


# ----------------------------------------------------------------------
# 1. Tool Discovery (Android SDK build-tools, dexdump, aapt, jadx, apktool)
# ----------------------------------------------------------------------
def find_tool(tool_name: str, sdk_root: str = None) -> str:
    """Find a binary in PATH, Android SDK, or common installation folders."""
    # 1. System PATH
    found = shutil.which(tool_name)
    if found:
        return found
    if os.name == "nt" and not tool_name.endswith(".exe") and not tool_name.endswith(".bat"):
        for ext in [".exe", ".bat", ".cmd"]:
            found = shutil.which(tool_name + ext)
            if found:
                return found

    # 2. Check Android SDK Build Tools
    sdk_candidates = []
    if sdk_root and os.path.exists(sdk_root):
        sdk_candidates.append(sdk_root)
    for env_var in ["ANDROID_HOME", "ANDROID_SDK_ROOT"]:
        val = os.environ.get(env_var)
        if val and os.path.exists(val):
            sdk_candidates.append(val)

    # Common Windows SDK paths
    home = Path.home()
    sdk_candidates.extend([
        str(home / "AppData" / "Local" / "Android" / "Sdk"),
        r"C:\Android\Sdk",
        r"C:\Program Files (x86)\Android\android-sdk",
    ])

    for sdk in sdk_candidates:
        bt_dir = os.path.join(sdk, "build-tools")
        if os.path.exists(bt_dir):
            versions = sorted(os.listdir(bt_dir), reverse=True)
            for v in versions:
                cand = os.path.join(bt_dir, v, tool_name + (".exe" if os.name == "nt" else ""))
                if os.path.exists(cand):
                    return cand

    return ""


# ----------------------------------------------------------------------
# 2. Pure-Python DEX File Parser (Headers, Classes, Strings)
# ----------------------------------------------------------------------
class DexParser:
    """Lightweight pure-Python DEX format parser."""

    def __init__(self, data: bytes):
        self.data = data
        self.parse_header()

    def parse_header(self):
        if len(self.data) < 112 or not self.data.startswith(b"dex\n"):
            raise ValueError("Invalid DEX header magic")

        self.version = self.data[4:7].decode("ascii", errors="ignore")
        (
            self.checksum,
            self.signature,
            self.file_size,
            self.header_size,
            self.endian_tag,
            self.link_size,
            self.link_off,
            self.map_off,
            self.string_ids_size,
            self.string_ids_off,
            self.type_ids_size,
            self.type_ids_off,
            self.proto_ids_size,
            self.proto_ids_off,
            self.field_ids_size,
            self.field_ids_off,
            self.method_ids_size,
            self.method_ids_off,
            self.class_defs_size,
            self.class_defs_off,
            self.data_size,
            self.data_off,
        ) = struct.unpack("<I20s20I", self.data[8:112])

    def get_string(self, idx: int) -> str:
        if idx >= self.string_ids_size:
            return ""
        off = struct.unpack("<I", self.data[self.string_ids_off + idx * 4 : self.string_ids_off + idx * 4 + 4])[0]
        # Read MUTF-8 length (ULEB128)
        p = off
        val = 0
        shift = 0
        while True:
            b = self.data[p]
            p += 1
            val |= (b & 0x7F) << shift
            if (b & 0x80) == 0:
                break
            shift += 7
        return self.data[p : p + val].decode("utf-8", errors="replace")

    def get_type_descriptor(self, type_idx: int) -> str:
        if type_idx >= self.type_ids_size:
            return ""
        descriptor_idx = struct.unpack("<I", self.data[self.type_ids_off + type_idx * 4 : self.type_ids_off + type_idx * 4 + 4])[0]
        return self.get_string(descriptor_idx)

    def get_class_descriptors(self) -> list:
        classes = []
        for i in range(self.class_defs_size):
            off = self.class_defs_off + i * 32
            class_idx = struct.unpack("<I", self.data[off : off + 4])[0]
            classes.append(self.get_type_descriptor(class_idx))
        return classes


# ----------------------------------------------------------------------
# 3. Pure-Python Binary AXML (AndroidManifest.xml) Minimal Decoder
# ----------------------------------------------------------------------
def decode_axml_strings(data: bytes) -> list:
    """Extract string pool from Android binary XML."""
    if len(data) < 8:
        return []
    magic, size = struct.unpack("<II", data[:8])
    if magic != 0x00080003:  # RES_XML_TYPE
        return []

    strings = []
    offset = 8
    while offset < len(data):
        chunk_type, chunk_size = struct.unpack("<II", data[offset : offset + 8])
        if chunk_type == 0x001C0001:  # RES_STRING_POOL_TYPE
            string_count, style_count, flags, strings_start, styles_start = struct.unpack(
                "<IIIII", data[offset + 8 : offset + 28]
            )
            is_utf8 = bool(flags & (1 << 8))
            pool_base = offset + strings_start
            offsets = []
            for i in range(string_count):
                off = struct.unpack("<I", data[offset + 28 + i * 4 : offset + 32 + i * 4])[0]
                offsets.append(off)

            for off in offsets:
                p = pool_base + off
                if p >= len(data):
                    continue
                if is_utf8:
                    # uleb128 char count + uleb128 byte count
                    while data[p] & 0x80: p += 1
                    p += 1
                    b_len = 0
                    shift = 0
                    while True:
                        b = data[p]
                        p += 1
                        b_len |= (b & 0x7F) << shift
                        if (b & 0x80) == 0: break
                        shift += 7
                    s = data[p : p + b_len].decode("utf-8", errors="replace")
                else:
                    char_len = struct.unpack("<H", data[p : p + 2])[0]
                    p += 2
                    s = data[p : p + char_len * 2].decode("utf-16le", errors="replace")
                strings.append(s)
            break
        offset += chunk_size
    return strings


def extract_manifest_info(data: bytes, aapt_path: str = None, apk_path: str = None) -> str:
    """Return readable manifest information."""
    if aapt_path and apk_path and os.path.exists(aapt_path):
        try:
            res = subprocess.run([aapt_path, "dump", "badging", apk_path], capture_output=True, text=True, errors="replace")
            if res.returncode == 0 and res.stdout:
                return res.stdout
            res2 = subprocess.run([aapt_path, "dump", "xmltree", apk_path, "AndroidManifest.xml"], capture_output=True, text=True, errors="replace")
            if res2.returncode == 0 and res2.stdout:
                return res2.stdout
        except Exception:
            pass

    # Pure Python fallback
    strings = decode_axml_strings(data)
    if not strings:
        return "[Could not decode binary AndroidManifest.xml]"

    lines = ["=== AndroidManifest.xml String Pool & Elements ==="]
    packages = [s for s in strings if "." in s and not s.startswith("android.") and not s.endswith(".xml")]
    permissions = [s for s in strings if "permission" in s.lower()]
    activities = [s for s in strings if "activity" in s.lower() or s.endswith("Activity")]

    lines.append(f"Strings Count: {len(strings)}")
    if packages:
        lines.append(f"Likely Package / Component Names:\n  " + "\n  ".join(packages[:15]))
    if permissions:
        lines.append(f"Permissions:\n  " + "\n  ".join(sorted(set(permissions))))
    if activities:
        lines.append(f"Activities:\n  " + "\n  ".join(sorted(set(activities))))

    lines.append("\nAll Manifest Strings:")
    for i, s in enumerate(strings):
        if s.strip():
            lines.append(f"  [{i:4d}] {s}")

    return "\n".join(lines)


# ----------------------------------------------------------------------
# 4. Main Disassembler Execution
# ----------------------------------------------------------------------
def disassemble_apk(
    apk_path: str,
    output_dir: str = None,
    find_query: str = None,
    classes_only: bool = False,
    decompile_java: bool = False,
    smali_output: bool = False,
    sdk_root: str = None
):
    apk_path = os.path.abspath(apk_path)
    if not os.path.isfile(apk_path):
        print(f"Error: APK file not found at '{apk_path}'")
        sys.exit(1)

    apk_name = Path(apk_path).stem
    if not output_dir:
        output_dir = os.path.join(os.path.dirname(apk_path), f"disasm_{apk_name}")
    output_dir = os.path.abspath(output_dir)
    os.makedirs(output_dir, exist_ok=True)

    print("=" * 65)
    print(f"APK Disassembler & Analyzer")
    print(f"Target APK : {apk_path}")
    print(f"Output Dir : {output_dir}")
    print("=" * 65)

    dexdump = find_tool("dexdump", sdk_root)
    aapt = find_tool("aapt", sdk_root)
    jadx = find_tool("jadx", sdk_root)
    apktool = find_tool("apktool", sdk_root)
    baksmali = find_tool("baksmali", sdk_root)

    print(f"[*] Tool Status:")
    print(f"    - dexdump  : {'[OK] ' + dexdump if dexdump else '[NOT FOUND] (Standard Android SDK tool)'}")
    print(f"    - aapt     : {'[OK] ' + aapt if aapt else '[NOT FOUND] (Android SDK build-tools)'}")
    print(f"    - jadx     : {'[OK] ' + jadx if jadx else '[NOT FOUND] (Optional Java decompiler)'}")
    print(f"    - baksmali : {'[OK] ' + baksmali if baksmali else '[NOT FOUND] (Optional smali tool)'}")
    print(f"    - apktool  : {'[OK] ' + apktool if apktool else '[NOT FOUND] (Optional resource/smali tool)'}")
    print()

    # Step 1: Open APK and inspect entries
    with zipfile.ZipFile(apk_path, "r") as z:
        namelist = z.namelist()
        dex_files = [n for n in namelist if re.match(r"^classes\d*\.dex$", n)]
        dex_files.sort(key=lambda x: (len(x), x))
        so_files = [n for n in namelist if n.endswith(".so")]
        has_manifest = "AndroidManifest.xml" in namelist

        print(f"[*] Archive Contents:")
        print(f"    - Total Files : {len(namelist)}")
        print(f"    - DEX Files   : {len(dex_files)} ({', '.join(dex_files)})")
        print(f"    - Native Libs : {len(so_files)} .so libraries")
        print(f"    - Manifest    : {'Found' if has_manifest else 'Missing'}")
        print()

        # Step 2: Extract & Decode AndroidManifest.xml
        if has_manifest:
            manifest_bytes = z.read("AndroidManifest.xml")
            manifest_info = extract_manifest_info(manifest_bytes, aapt, apk_path)
            manifest_out = os.path.join(output_dir, "AndroidManifest_info.txt")
            with open(manifest_out, "w", encoding="utf-8") as f:
                f.write(manifest_info)
            print(f"[+] Decoded AndroidManifest saved to: {manifest_out}")

        # Step 3: Parse and Disassemble DEX files
        dex_dir = os.path.join(output_dir, "dex")
        os.makedirs(dex_dir, exist_ok=True)

        disasm_dir = os.path.join(output_dir, "disassembly")
        os.makedirs(disasm_dir, exist_ok=True)

        all_classes = []
        found_matches = []

        for dex_name in dex_files:
            print(f"[*] Processing {dex_name}...")
            dex_data = z.read(dex_name)
            dex_out_path = os.path.join(dex_dir, dex_name)
            with open(dex_out_path, "wb") as f:
                f.write(dex_data)

            # Pure Python DEX analysis
            try:
                parser = DexParser(dex_data)
                classes = parser.get_class_descriptors()
                all_classes.extend([(dex_name, c) for c in classes])
                print(f"    - Version: {parser.version}, Classes: {parser.class_defs_size}, Methods: {parser.method_ids_size}, Strings: {parser.string_ids_size}")
            except Exception as e:
                print(f"    - Pure parser warning: {e}")

            # Disassemble via dexdump if available
            if dexdump and not classes_only:
                disasm_txt = os.path.join(disasm_dir, f"{dex_name}.disasm.txt")
                print(f"    - Disassembling bytecode -> {os.path.basename(disasm_txt)} ...")
                cmd = [dexdump, "-d", dex_out_path]
                with open(disasm_txt, "w", encoding="utf-8", errors="replace") as out_f:
                    res = subprocess.run(cmd, stdout=out_f, stderr=subprocess.PIPE, text=True)
                    if res.returncode != 0:
                        print(f"    [!] dexdump warning: {res.stderr[:200]}")
                    else:
                        print(f"    [+] Disassembly complete ({os.path.getsize(disasm_txt):,} bytes)")

                # If searching for a query, search inside this disassembly file
                if find_query and os.path.exists(disasm_txt):
                    with open(disasm_txt, "r", encoding="utf-8", errors="replace") as df:
                        lines = df.readlines()
                    matched_indices = [i for i, line in enumerate(lines) if find_query.lower() in line.lower()]
                    for idx in matched_indices:
                        start = max(0, idx - 5)
                        end = min(len(lines), idx + 15)
                        snippet = "".join(lines[start:end])
                        found_matches.append((dex_name, lines[idx].strip(), snippet))

        # Save complete class list
        classes_out = os.path.join(output_dir, "all_classes.txt")
        with open(classes_out, "w", encoding="utf-8") as f:
            f.write(f"Total Classes in {len(dex_files)} DEX files: {len(all_classes)}\n\n")
            for dex_name, c in all_classes:
                f.write(f"[{dex_name}] {c}\n")
        print(f"\n[+] Total class index saved to: {classes_out} ({len(all_classes)} classes)")

        # Step 4: Extract Native Libraries (.so)
        if so_files:
            lib_dir = os.path.join(output_dir, "lib")
            os.makedirs(lib_dir, exist_ok=True)
            for so in so_files:
                target_so = os.path.join(output_dir, so)
                os.makedirs(os.path.dirname(target_so), exist_ok=True)
                with open(target_so, "wb") as f:
                    f.write(z.read(so))
            print(f"[+] Native libraries extracted to: {lib_dir}")

        # Step 5: Optional Smali Disassembly (baksmali or apktool)
        if smali_output:
            if apktool:
                smali_dir = os.path.join(output_dir, "apktool_decoded")
                print(f"\n[*] Running apktool for complete resources & Smali disassembly...")
                subprocess.run([apktool, "d", "-f", apk_path, "-o", smali_dir], capture_output=True)
                print(f"[+] Apktool output saved to: {smali_dir}")
            elif baksmali:
                smali_dir = os.path.join(output_dir, "smali")
                os.makedirs(smali_dir, exist_ok=True)
                for dex_name in dex_files:
                    d_path = os.path.join(dex_dir, dex_name)
                    out_s = os.path.join(smali_dir, dex_name.replace(".dex", ""))
                    print(f"[*] Running baksmali on {dex_name}...")
                    subprocess.run([baksmali, "d", d_path, "-o", out_s], capture_output=True)
                print(f"[+] Smali files saved to: {smali_dir}")
            else:
                print(f"\n[!] Notice: Neither 'apktool' nor 'baksmali' was found in PATH.")
                print(f"    Bytecode is already fully disassembled in text format via dexdump in {disasm_dir}.")

        # Step 6: Optional Java Decompilation (jadx)
        if decompile_java:
            if jadx:
                java_src_dir = os.path.join(output_dir, "jadx_src")
                print(f"\n[*] Running jadx decompiler to generate Java source code...")
                subprocess.run([jadx, "-d", java_src_dir, apk_path], capture_output=True)
                print(f"[+] Decompiled Java source code saved to: {java_src_dir}")
            else:
                print(f"\n[!] Notice: 'jadx' was not found in PATH. Install jadx to decompile to .java.")

    # Step 7: Search Results Output
    if find_query:
        print("\n" + "=" * 65)
        print(f"SEARCH RESULTS FOR QUERY: '{find_query}'")
        print("=" * 65)
        if not found_matches:
            # Check in class names
            class_matches = [(d, c) for (d, c) in all_classes if find_query.lower() in c.lower()]
            if class_matches:
                print(f"Found {len(class_matches)} matching class names:")
                for d, c in class_matches[:50]:
                    print(f"  [{d}] {c}")
            else:
                print(f"No direct matches found for '{find_query}'.")
        else:
            print(f"Found {len(found_matches)} match(es) in Dalvik bytecode disassembly:\n")
            for i, (dex_name, matched_line, snippet) in enumerate(found_matches[:10], 1):
                print(f"--- Match #{i} in [{dex_name}] ---")
                print(f"Matched Line: {matched_line}")
                print("Context:")
                for s_line in snippet.splitlines():
                    print(f"    {s_line}")
                print()

    print("\n" + "=" * 65)
    print(f"ALL TASKS COMPLETED SUCCESSFULLY!")
    print(f"Results located at: {output_dir}")
    print("=" * 65)


# ----------------------------------------------------------------------
# CLI Entrypoint
# ----------------------------------------------------------------------
def main():
    parser = argparse.ArgumentParser(
        description="Universal APK Disassembler & Inspection Tool",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
Examples:
  python apk_disasm.py app.apk
  python apk_disasm.py app.apk -o ./my_disasm
  python apk_disasm.py app.apk --find SecretMediaViewer
  python apk_disasm.py app.apk --find openMedia
  python apk_disasm.py app.apk --classes
  python apk_disasm.py app.apk --smali
  python apk_disasm.py app.apk --decompile
        """
    )
    parser.add_argument("apk", help="Path to the target .apk file")
    parser.add_argument("-o", "--output", help="Directory to save disassembly and extracted files", default=None)
    parser.add_argument("--find", help="Search for a specific class, method, or string across all DEX files", default=None)
    parser.add_argument("--classes", help="Dump class list only without full bytecode disassembly", action="store_true")
    parser.add_argument("--smali", help="Disassemble into .smali files (requires baksmali or apktool)", action="store_true")
    parser.add_argument("--decompile", help="Decompile into .java source code (requires jadx)", action="store_true")
    parser.add_argument("--sdk-path", help="Custom path to Android SDK root directory", default=None)

    args = parser.parse_args()
    disassemble_apk(
        apk_path=args.apk,
        output_dir=args.output,
        find_query=args.find,
        classes_only=args.classes,
        decompile_java=args.decompile,
        smali_output=args.smali,
        sdk_root=args.sdk_path
    )


if __name__ == "__main__":
    main()
