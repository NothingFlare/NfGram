#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Universal Multi-Format Disassembler & Binary Analyzer (.apk / .ipa / .exe / .dll)
Author: NfGram Project Utility
Supports:
  - .apk : Android Application Package (DEX Dalvik disassembly, Manifest decode, native libs)
  - .ipa : iOS Application Archive (Payload extraction, Info.plist decode, Mach-O ARM64 disassembly)
  - .exe / .dll : Windows Portable Executable (PE headers, Imports/Exports, x86/x64 disassembly)

Auto-detects format by file extension (suffix) and file magic bytes.
Cross-platform (Windows / Linux / macOS). Uses Python 3.8+ and Capstone engine.
"""

import sys
import os
import io
import re
import glob
import shutil
import struct
import zipfile
import plistlib
import argparse
import subprocess
from pathlib import Path

# Optional Capstone disassembler engine
try:
    import capstone
    HAS_CAPSTONE = True
except ImportError:
    HAS_CAPSTONE = False


# =====================================================================
# 1. SDK / External Tool Discovery (dexdump, aapt, jadx, apktool, etc.)
# =====================================================================
def find_tool(tool_name: str, sdk_root: str = None) -> str:
    """Find a binary in PATH, Android SDK, or standard locations."""
    found = shutil.which(tool_name)
    if found:
        return found
    if os.name == "nt" and not tool_name.endswith((".exe", ".bat", ".cmd")):
        for ext in [".exe", ".bat", ".cmd"]:
            found = shutil.which(tool_name + ext)
            if found:
                return found

    sdk_candidates = []
    if sdk_root and os.path.exists(sdk_root):
        sdk_candidates.append(sdk_root)
    for env_var in ["ANDROID_HOME", "ANDROID_SDK_ROOT"]:
        val = os.environ.get(env_var)
        if val and os.path.exists(val):
            sdk_candidates.append(val)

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


# =====================================================================
# 2. EXE / DLL (Windows PE Format) Disassembler & Analyzer
# =====================================================================
class PeDisassembler:
    """Disassembler and analyzer for Windows PE binaries (.exe, .dll)."""

    def __init__(self, data: bytes):
        self.data = data
        self.parse_pe()

    def parse_pe(self):
        if len(self.data) < 64 or self.data[:2] != b"MZ":
            raise ValueError("Not a valid DOS/PE executable (missing 'MZ' magic)")

        self.e_lfanew = struct.unpack("<I", self.data[60:64])[0]
        if self.e_lfanew + 24 > len(self.data):
            raise ValueError("Invalid PE header offset")

        pe_sig = self.data[self.e_lfanew : self.e_lfanew + 4]
        if pe_sig != b"PE\0\0":
            raise ValueError(f"Invalid PE signature: {pe_sig!r}")

        coff_hdr = self.data[self.e_lfanew + 4 : self.e_lfanew + 24]
        (
            self.machine,
            self.num_sections,
            self.time_date_stamp,
            self.ptr_symbol_table,
            self.num_symbols,
            self.size_opt_header,
            self.characteristics,
        ) = struct.unpack("<HHIIIHH", coff_hdr)

        self.is_64bit = False
        self.entry_point = 0
        self.image_base = 0x400000
        self.sections = []
        self.imports = []
        self.exports = []

        # Optional Header
        opt_start = self.e_lfanew + 24
        if self.size_opt_header >= 2:
            opt_magic = struct.unpack("<H", self.data[opt_start : opt_start + 2])[0]
            self.is_64bit = (opt_magic == 0x20B)  # PE32+ (64-bit)
            if self.is_64bit:
                self.entry_point = struct.unpack("<I", self.data[opt_start + 16 : opt_start + 20])[0]
                self.image_base = struct.unpack("<Q", self.data[opt_start + 24 : opt_start + 32])[0]
            else:
                self.entry_point = struct.unpack("<I", self.data[opt_start + 16 : opt_start + 20])[0]
                self.image_base = struct.unpack("<I", self.data[opt_start + 28 : opt_start + 32])[0]

        # Section Headers
        sec_start = opt_start + self.size_opt_header
        for i in range(self.num_sections):
            off = sec_start + i * 40
            sec_bytes = self.data[off : off + 40]
            name = sec_bytes[:8].rstrip(b"\0").decode("ascii", errors="replace")
            vsize, vaddr, raw_size, raw_off, _, _, _, _, chars = struct.unpack("<IIIIIIHHI", sec_bytes[8:40])
            self.sections.append({
                "name": name,
                "vsize": vsize,
                "vaddr": vaddr,
                "raw_size": raw_size,
                "raw_off": raw_off,
                "chars": chars,
                "executable": bool(chars & 0x20000000) or (name == ".text")
            })

        self.parse_imports_exports(opt_start)

    def rva_to_offset(self, rva: int) -> int:
        for s in self.sections:
            if s["vaddr"] <= rva < s["vaddr"] + max(s["vsize"], s["raw_size"]):
                return s["raw_off"] + (rva - s["vaddr"])
        return -1

    def parse_imports_exports(self, opt_start: int):
        # Data directories:
        # Directory 0: Export Table
        # Directory 1: Import Table
        dirs_offset = opt_start + (112 if self.is_64bit else 96)
        if len(self.data) >= dirs_offset + 16:
            exp_rva, exp_size = struct.unpack("<II", self.data[dirs_offset : dirs_offset + 8])
            imp_rva, imp_size = struct.unpack("<II", self.data[dirs_offset + 8 : dirs_offset + 16])

            # Parse Imports
            if imp_rva > 0:
                imp_off = self.rva_to_offset(imp_rva)
                if imp_off > 0 and imp_off < len(self.data):
                    curr = imp_off
                    while curr + 20 <= len(self.data):
                        orig_thunk, _, _, name_rva, thunk = struct.unpack("<IIIII", self.data[curr : curr + 20])
                        if name_rva == 0 and thunk == 0:
                            break
                        dll_off = self.rva_to_offset(name_rva)
                        dll_name = ""
                        if 0 <= dll_off < len(self.data):
                            end = self.data.find(b"\0", dll_off)
                            dll_name = self.data[dll_off:end].decode("ascii", errors="ignore")

                        thunk_rva = orig_thunk if orig_thunk != 0 else thunk
                        funcs = []
                        if thunk_rva != 0:
                            t_off = self.rva_to_offset(thunk_rva)
                            step = 8 if self.is_64bit else 4
                            while 0 <= t_off + step <= len(self.data):
                                val = struct.unpack("<Q" if self.is_64bit else "<I", self.data[t_off : t_off + step])[0]
                                if val == 0:
                                    break
                                # If ordinal flag not set
                                ord_flag = 0x8000000000000000 if self.is_64bit else 0x80000000
                                if not (val & ord_flag):
                                    name_data_off = self.rva_to_offset(val)
                                    if 0 <= name_data_off + 2 < len(self.data):
                                        fn_name_off = name_data_off + 2
                                        end = self.data.find(b"\0", fn_name_off)
                                        fn_name = self.data[fn_name_off:end].decode("ascii", errors="ignore")
                                        if fn_name:
                                            funcs.append(fn_name)
                                t_off += step
                        self.imports.append({"dll": dll_name, "functions": funcs})
                        curr += 20

            # Parse Exports
            if exp_rva > 0:
                exp_off = self.rva_to_offset(exp_rva)
                if 0 <= exp_off + 40 <= len(self.data):
                    num_names, names_rva = struct.unpack("<II", self.data[exp_off + 24 : exp_off + 32])
                    n_off = self.rva_to_offset(names_rva)
                    if 0 <= n_off < len(self.data):
                        for i in range(min(num_names, 1000)):
                            fn_rva = struct.unpack("<I", self.data[n_off + i * 4 : n_off + (i + 1) * 4])[0]
                            str_off = self.rva_to_offset(fn_rva)
                            if 0 <= str_off < len(self.data):
                                end = self.data.find(b"\0", str_off)
                                self.exports.append(self.data[str_off:end].decode("ascii", errors="ignore"))

    def disassemble(self, max_instructions: int = 10000) -> str:
        out = []
        machine_name = "x86_64 (AMD64)" if self.machine == 0x8664 else ("x86 (32-bit)" if self.machine == 0x14C else f"0x{self.machine:x}")
        out.append(f"PE Binary Architecture: {machine_name}")
        out.append(f"Image Base: 0x{self.image_base:x}")
        out.append(f"Entry Point RVA: 0x{self.entry_point:x} (VA: 0x{self.image_base + self.entry_point:x})")
        out.append(f"Sections Count: {len(self.sections)}")
        out.append("\nSection Table:")
        for s in self.sections:
            flags = []
            if s["executable"]: flags.append("EXEC")
            if s["chars"] & 0x40000000: flags.append("READ")
            if s["chars"] & 0x80000000: flags.append("WRITE")
            out.append(f"  {s['name']:<10} VAddr: 0x{s['vaddr']:08x}  VSize: {s['vsize']:<8} RawOff: 0x{s['raw_off']:08x}  RawSize: {s['raw_size']:<8} [{' '.join(flags)}]")

        if self.imports:
            out.append(f"\nImported DLLs ({len(self.imports)} modules):")
            for imp in self.imports:
                out.append(f"  [{imp['dll']}] - {len(imp['functions'])} functions")
                for fn in imp["functions"][:10]:
                    out.append(f"      {fn}")
                if len(imp["functions"]) > 10:
                    out.append(f"      ... and {len(imp['functions']) - 10} more")

        if self.exports:
            out.append(f"\nExported Functions ({len(self.exports)} symbols):")
            for exp in self.exports[:30]:
                out.append(f"  {exp}")
            if len(self.exports) > 30:
                out.append(f"  ... and {len(self.exports) - 30} more")

        out.append("\n" + "=" * 65)
        out.append("DISASSEMBLY OF CODE SECTIONS")
        out.append("=" * 65)

        if not HAS_CAPSTONE:
            out.append("[!] Capstone disassembler engine is not available. Install with: pip install capstone")
            return "\n".join(out)

        mode = capstone.CS_MODE_64 if self.is_64bit else capstone.CS_MODE_32
        md = capstone.Cs(capstone.CS_ARCH_X86, mode)

        total_disasm = 0
        for s in self.sections:
            if not s["executable"]:
                continue
            out.append(f"\n--- Disassembly for Section {s['name']} (Base: 0x{self.image_base + s['vaddr']:x}) ---")
            code_bytes = self.data[s["raw_off"] : s["raw_off"] + s["raw_size"]]
            sec_ins_count = 0
            for ins in md.disasm(code_bytes, self.image_base + s["vaddr"]):
                out.append(f"  0x{ins.address:016x}:  {ins.bytes.hex(' '):<20}  {ins.mnemonic:<8} {ins.op_str}")
                sec_ins_count += 1
                total_disasm += 1
                if total_disasm >= max_instructions:
                    out.append(f"\n[Truncated disassembly at {max_instructions} instructions limit. Use --all to dump full file.]")
                    break
            if total_disasm >= max_instructions:
                break

        return "\n".join(out)


# =====================================================================
# 3. IPA (iOS Application Archive / Mach-O) Disassembler & Analyzer
# =====================================================================
class IpaDisassembler:
    """Disassembler and analyzer for iOS IPA archives and Mach-O binaries."""

    def __init__(self, ipa_path: str):
        self.ipa_path = ipa_path
        self.info_plist = {}
        self.app_dir = ""
        self.executable_name = ""

    def process(self, output_dir: str, max_instructions: int = 10000):
        out_report = []
        out_report.append("=" * 65)
        out_report.append(f"IPA Disassembly & Metadata Report")
        out_report.append(f"Target: {self.ipa_path}")
        out_report.append("=" * 65)

        with zipfile.ZipFile(self.ipa_path, "r") as z:
            namelist = z.namelist()
            # 1. Find App Bundle inside Payload/
            payload_apps = [n for n in namelist if n.startswith("Payload/") and n.endswith(".app/")]
            if not payload_apps:
                payload_apps = list(set(n.split(".app/")[0] + ".app/" for n in namelist if ".app/" in n))
            if not payload_apps:
                raise ValueError("Not a valid IPA archive (Payload/*.app directory missing)")

            self.app_dir = payload_apps[0]
            out_report.append(f"App Bundle: {self.app_dir}")

            # 2. Extract and parse Info.plist
            info_plist_path = self.app_dir + "Info.plist"
            if info_plist_path in namelist:
                plist_data = z.read(info_plist_path)
                try:
                    self.info_plist = plistlib.loads(plist_data)
                    out_report.append("\nApp Identity & Configuration (Info.plist):")
                    for k in ["CFBundleDisplayName", "CFBundleName", "CFBundleIdentifier", "CFBundleShortVersionString", "CFBundleVersion", "MinimumOSVersion", "DTSDKName"]:
                        if k in self.info_plist:
                            out_report.append(f"  {k:<30}: {self.info_plist[k]}")
                    self.executable_name = self.info_plist.get("CFBundleExecutable", "")
                except Exception as e:
                    out_report.append(f"  [!] Info.plist parse error: {e}")

            if not self.executable_name:
                # Fallback: find primary binary without extension inside app dir
                cands = [n for n in namelist if n.startswith(self.app_dir) and "/" not in n[len(self.app_dir):] and "." not in n[len(self.app_dir):]]
                if cands:
                    self.executable_name = os.path.basename(cands[0])

            out_report.append(f"Main Executable: {self.executable_name}")

            # 3. Find embedded Frameworks
            frameworks = [n for n in namelist if ".framework/" in n and n.endswith(".dylib") or (n.startswith(self.app_dir + "Frameworks/") and n.endswith(".framework/"))]
            if frameworks:
                out_report.append(f"\nEmbedded Frameworks ({len(frameworks)} items):")
                for fw in frameworks[:20]:
                    out_report.append(f"  {fw}")

            # 4. Extract Main Mach-O binary
            exec_path_in_zip = self.app_dir + self.executable_name
            if exec_path_in_zip in namelist:
                macho_bytes = z.read(exec_path_in_zip)
                saved_exec = os.path.join(output_dir, self.executable_name)
                with open(saved_exec, "wb") as f:
                    f.write(macho_bytes)
                out_report.append(f"\n[+] Extracted Mach-O binary to: {saved_exec} ({len(macho_bytes):,} bytes)")

                # Disassemble Mach-O ARM64
                macho_disasm = self.disassemble_macho(macho_bytes, max_instructions)
                out_report.append("\n" + macho_disasm)
            else:
                out_report.append(f"\n[!] Executable '{exec_path_in_zip}' not found in archive.")

        report_file = os.path.join(output_dir, "ipa_disassembly_report.txt")
        with open(report_file, "w", encoding="utf-8") as f:
            f.write("\n".join(out_report))
        print(f"[+] Full IPA report saved to: {report_file}")
        return "\n".join(out_report)

    def disassemble_macho(self, data: bytes, max_instructions: int = 10000) -> str:
        out = []
        if len(data) < 32:
            return "[Invalid Mach-O data: too short]"

        magic = struct.unpack("<I", data[:4])[0]
        # Check FAT Universal Binary (0xCAFEBABE / 0xBEBAFECA)
        macho_slices = []
        if magic in (0xCAFEBABE, 0xBEBAFECA):
            endian = ">" if magic == 0xCAFEBABE else "<"
            nfat = struct.unpack(endian + "I", data[4:8])[0]
            out.append(f"FAT Universal Binary ({nfat} architectures):")
            for i in range(nfat):
                cputype, cpusubtype, offset, size, align = struct.unpack(endian + "IIIII", data[8 + i * 20 : 28 + i * 20])
                arch_name = "ARM64" if cputype == 0x0100000C else ("x86_64" if cputype == 0x01000007 else f"0x{cputype:x}")
                out.append(f"  Architecture: {arch_name} (offset: 0x{offset:x}, size: {size} bytes)")
                macho_slices.append((cputype, offset, size))
        else:
            macho_slices.append((None, 0, len(data)))

        # Prioritize ARM64 slice
        chosen_slice = macho_slices[0]
        for sl in macho_slices:
            if sl[0] == 0x0100000C:  # ARM64
                chosen_slice = sl
                break

        offset = chosen_slice[1]
        sl_data = data[offset : offset + chosen_slice[2]]
        sl_magic = struct.unpack("<I", sl_data[:4])[0]

        is_64bit = (sl_magic == 0xFEEDFACF)
        cputype, cpusubtype, filetype, ncmds, sizeofcmds, flags = struct.unpack("<IIIIII", sl_data[4:28])
        cpu_name = "ARM64" if cputype == 0x0100000C else ("x86_64" if cputype == 0x01000007 else f"0x{cputype:x}")

        out.append(f"\nMach-O Header:")
        out.append(f"  Magic      : 0x{sl_magic:08x} ({'64-bit' if is_64bit else '32-bit'})")
        out.append(f"  CPU Type   : {cpu_name}")
        out.append(f"  Commands   : {ncmds} load commands ({sizeofcmds} bytes)")

        # Parse Load Commands
        cmd_off = 32 if is_64bit else 28
        code_sections = []
        linked_dylibs = []

        for _ in range(ncmds):
            if cmd_off + 8 > len(sl_data):
                break
            cmd, cmdsize = struct.unpack("<II", sl_data[cmd_off : cmd_off + 8])
            if cmd == 0x19:  # LC_SEGMENT_64
                segname = sl_data[cmd_off + 8 : cmd_off + 24].rstrip(b"\0").decode("ascii", errors="ignore")
                vmaddr, vmsize, fileoff, filesize, _, _, nsects, _ = struct.unpack("<QQQQIIII", sl_data[cmd_off + 24 : cmd_off + 72])
                s_off = cmd_off + 72
                for _ in range(nsects):
                    sectname = sl_data[s_off : s_off + 16].rstrip(b"\0").decode("ascii", errors="ignore")
                    addr, size, s_fileoff = struct.unpack("<QQI", sl_data[s_off + 32 : s_off + 52])
                    code_sections.append({
                        "segname": segname,
                        "sectname": sectname,
                        "addr": addr,
                        "size": size,
                        "fileoff": s_fileoff
                    })
                    s_off += 80
            elif cmd in (0x0C, 0x1C):  # LC_LOAD_DYLIB, LC_LOAD_WEAK_DYLIB
                name_off = struct.unpack("<I", sl_data[cmd_off + 8 : cmd_off + 12])[0]
                end = sl_data.find(b"\0", cmd_off + name_off)
                dylib_name = sl_data[cmd_off + name_off : end].decode("utf-8", errors="ignore")
                linked_dylibs.append(dylib_name)

            cmd_off += cmdsize

        if linked_dylibs:
            out.append(f"\nLinked Dynamic Libraries ({len(linked_dylibs)} libraries):")
            for d in linked_dylibs:
                out.append(f"  {d}")

        out.append("\n" + "=" * 65)
        out.append("DISASSEMBLY OF MACH-O CODE SECTIONS")
        out.append("=" * 65)

        if not HAS_CAPSTONE:
            out.append("[!] Capstone disassembler engine is not installed (pip install capstone).")
            return "\n".join(out)

        # Disassemble __TEXT,__text
        md = capstone.Cs(capstone.CS_ARCH_ARM64, capstone.CS_MODE_ARM)
        text_sections = [s for s in code_sections if s["sectname"] == "__text"]

        total_disasm = 0
        for s in text_sections:
            out.append(f"\n--- Section {s['segname']},{s['sectname']} (Addr: 0x{s['addr']:x}, Size: {s['size']} bytes) ---")
            code_bytes = sl_data[s["fileoff"] : s["fileoff"] + s["size"]]
            for ins in md.disasm(code_bytes, s["addr"]):
                out.append(f"  0x{ins.address:016x}:  {ins.bytes.hex(' '):<16}  {ins.mnemonic:<8} {ins.op_str}")
                total_disasm += 1
                if total_disasm >= max_instructions:
                    out.append(f"\n[Truncated disassembly at {max_instructions} instructions limit.]")
                    break
            if total_disasm >= max_instructions:
                break

        return "\n".join(out)


# =====================================================================
# 4. APK (Android Package / DEX) Disassembler & Analyzer
# =====================================================================
class DexParser:
    """Pure-Python DEX format parser for quick class and method inventory."""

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
        p = off
        val = 0; shift = 0
        while True:
            b = self.data[p]; p += 1
            val |= (b & 0x7F) << shift
            if (b & 0x80) == 0: break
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


def disassemble_apk(
    apk_path: str,
    output_dir: str,
    find_query: str = None,
    classes_only: bool = False,
    sdk_root: str = None
):
    dexdump = find_tool("dexdump", sdk_root)
    aapt = find_tool("aapt", sdk_root)

    print(f"[*] Android Tools Status:")
    print(f"    - dexdump  : {'[OK] ' + dexdump if dexdump else '[NOT FOUND] (Android SDK build-tools)'}")
    print(f"    - aapt     : {'[OK] ' + aapt if aapt else '[NOT FOUND] (Android SDK build-tools)'}")

    with zipfile.ZipFile(apk_path, "r") as z:
        namelist = z.namelist()
        dex_files = [n for n in namelist if re.match(r"^classes\d*\.dex$", n)]
        dex_files.sort(key=lambda x: (len(x), x))
        so_files = [n for n in namelist if n.endswith(".so")]

        # Extract Manifest info
        if "AndroidManifest.xml" in namelist and aapt:
            try:
                res = subprocess.run([aapt, "dump", "badging", apk_path], capture_output=True, text=True, errors="replace")
                if res.returncode == 0:
                    with open(os.path.join(output_dir, "manifest_badging.txt"), "w", encoding="utf-8") as f:
                        f.write(res.stdout)
                    print(f"[+] Decoded package info saved to: manifest_badging.txt")
            except Exception:
                pass

        # Disassemble DEX files
        dex_dir = os.path.join(output_dir, "dex")
        os.makedirs(dex_dir, exist_ok=True)
        disasm_dir = os.path.join(output_dir, "disassembly")
        os.makedirs(disasm_dir, exist_ok=True)

        all_classes = []
        found_matches = []

        for dex_name in dex_files:
            dex_data = z.read(dex_name)
            dex_out = os.path.join(dex_dir, dex_name)
            with open(dex_out, "wb") as f:
                f.write(dex_data)

            # Pure Python class parsing
            try:
                parser = DexParser(dex_data)
                cls = parser.get_class_descriptors()
                all_classes.extend([(dex_name, c) for c in cls])
                print(f"[*] {dex_name}: Classes={parser.class_defs_size}, Methods={parser.method_ids_size}, Strings={parser.string_ids_size}")
            except Exception as e:
                print(f"[*] {dex_name} parse warning: {e}")

            # Disassemble via dexdump
            if dexdump and not classes_only:
                disasm_txt = os.path.join(disasm_dir, f"{dex_name}.disasm.txt")
                subprocess.run([dexdump, "-d", "-o", disasm_txt, dex_out], capture_output=True)
                print(f"    [+] Disassembled -> {dex_name}.disasm.txt")

                if find_query and os.path.exists(disasm_txt):
                    with open(disasm_txt, "r", encoding="utf-8", errors="replace") as df:
                        lines = df.readlines()
                    for idx, line in enumerate(lines):
                        if find_query.lower() in line.lower():
                            snippet = "".join(lines[max(0, idx - 4) : min(len(lines), idx + 10)])
                            found_matches.append((dex_name, line.strip(), snippet))

        # Save class inventory
        with open(os.path.join(output_dir, "all_classes.txt"), "w", encoding="utf-8") as f:
            f.write(f"Total Classes: {len(all_classes)}\n\n")
            for d, c in all_classes:
                f.write(f"[{d}] {c}\n")
        print(f"[+] Total class index saved to: all_classes.txt ({len(all_classes)} classes)")

        # Extract native libs
        if so_files:
            for so in so_files:
                target_so = os.path.join(output_dir, so)
                os.makedirs(os.path.dirname(target_so), exist_ok=True)
                with open(target_so, "wb") as f:
                    f.write(z.read(so))
            print(f"[+] Extracted {len(so_files)} native libraries (.so) to lib/")

    # Output search results
    if find_query:
        print("\n" + "=" * 65)
        print(f"SEARCH RESULTS FOR: '{find_query}'")
        print("=" * 65)
        if not found_matches:
            c_matches = [(d, c) for d, c in all_classes if find_query.lower() in c.lower()]
            if c_matches:
                print(f"Found {len(c_matches)} matching classes:")
                for d, c in c_matches[:30]:
                    print(f"  [{d}] {c}")
            else:
                print(f"No matches found for '{find_query}'.")
        else:
            print(f"Found {len(found_matches)} match(es) in Dalvik bytecode:\n")
            for i, (dex_name, l, snippet) in enumerate(found_matches[:8], 1):
                print(f"--- Match #{i} in [{dex_name}] ---")
                print(f"Line: {l}")
                print("Context:\n" + snippet + "\n")


# =====================================================================
# 5. Format Detection & Main Dispatcher
# =====================================================================
def detect_and_disassemble(
    file_path: str,
    output_dir: str = None,
    find_query: str = None,
    classes_only: bool = False,
    max_instructions: int = 10000,
    sdk_root: str = None
):
    file_path = os.path.abspath(file_path)
    if not os.path.isfile(file_path):
        print(f"Error: Target file not found at '{file_path}'")
        sys.exit(1)

    stem = Path(file_path).stem
    ext = Path(file_path).suffix.lower()

    if not output_dir:
        output_dir = os.path.join(os.path.dirname(file_path), f"disasm_{stem}")
    output_dir = os.path.abspath(output_dir)
    os.makedirs(output_dir, exist_ok=True)

    print("=" * 65)
    print("UNIVERSAL BINARY DISASSEMBLER & ANALYZER")
    print(f"Target File : {file_path}")
    print(f"Extension   : {ext if ext else '(none)'}")
    print(f"Output Dir  : {output_dir}")
    print("=" * 65)

    # 1. Detect by suffix (extension)
    if ext == ".apk":
        print("[*] Suffix detected: .apk (Android Application Package)")
        disassemble_apk(file_path, output_dir, find_query, classes_only, sdk_root)

    elif ext == ".ipa":
        print("[*] Suffix detected: .ipa (iOS Application Archive)")
        ipa = IpaDisassembler(file_path)
        ipa.process(output_dir, max_instructions)

    elif ext in (".exe", ".dll", ".sys"):
        print(f"[*] Suffix detected: {ext} (Windows Portable Executable)")
        with open(file_path, "rb") as f:
            data = f.read()
        pe = PeDisassembler(data)
        report = pe.disassemble(max_instructions)
        out_txt = os.path.join(output_dir, f"{stem}_disassembly.txt")
        with open(out_txt, "w", encoding="utf-8") as f:
            f.write(report)
        print(f"[+] Disassembly and PE report saved to: {out_txt}")
        # Print preview to console
        print("\n--- Summary Preview ---")
        for line in report.splitlines()[:35]:
            print(line)

    else:
        # Fallback: Auto-detect by Magic Header Bytes
        print(f"[*] Unknown suffix '{ext}'. Inspecting magic bytes...")
        with open(file_path, "rb") as f:
            magic = f.read(4)

        if magic[:2] == b"MZ":
            print("[+] Magic matched: Windows PE executable (MZ)")
            with open(file_path, "rb") as f: data = f.read()
            pe = PeDisassembler(data)
            report = pe.disassemble(max_instructions)
            out_txt = os.path.join(output_dir, f"{stem}_disassembly.txt")
            with open(out_txt, "w", encoding="utf-8") as f: f.write(report)
            print(f"[+] Saved to: {out_txt}")

        elif magic.startswith(b"PK\x03\x04"):
            # ZIP archive: check if APK or IPA
            with zipfile.ZipFile(file_path, "r") as z:
                names = z.namelist()
            if any(n.startswith("Payload/") for n in names):
                print("[+] Magic matched: iOS IPA archive (Payload directory found)")
                ipa = IpaDisassembler(file_path)
                ipa.process(output_dir, max_instructions)
            else:
                print("[+] Magic matched: Android APK package (ZIP/DEX found)")
                disassemble_apk(file_path, output_dir, find_query, classes_only, sdk_root)

        elif magic in (b"\xcf\xfa\xed\xfe", b"\xce\xfa\xed\xfe", b"\xca\xfe\xba\xbe"):
            print("[+] Magic matched: Standalone Mach-O binary")
            with open(file_path, "rb") as f: data = f.read()
            ipa = IpaDisassembler(file_path)
            report = ipa.disassemble_macho(data, max_instructions)
            out_txt = os.path.join(output_dir, f"{stem}_macho_disasm.txt")
            with open(out_txt, "w", encoding="utf-8") as f: f.write(report)
            print(f"[+] Saved to: {out_txt}")

        else:
            print(f"Error: Unsupported binary format (magic: {magic.hex()})")
            sys.exit(1)

    print("\n" + "=" * 65)
    print("FINISHED! All artifacts written to:")
    print(f"  {output_dir}")
    print("=" * 65)


def main():
    parser = argparse.ArgumentParser(
        description="Universal Binary Disassembler & Inspector (.apk, .ipa, .exe, .dll)",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
Examples:
  # Disassemble Android APK
  python universal_disasm.py app.apk
  python universal_disasm.py app.apk --find MainActivity

  # Disassemble Windows Executable or DLL
  python universal_disasm.py program.exe
  python universal_disasm.py library.dll -o ./output_folder

  # Disassemble iOS IPA
  python universal_disasm.py app.ipa
  python universal_disasm.py app.ipa --max-ins 50000
        """
    )
    parser.add_argument("binary", help="Path to .apk, .ipa, or .exe/.dll file")
    parser.add_argument("-o", "--output", help="Directory to save disassembly and extracted files", default=None)
    parser.add_argument("--find", help="Search query (class, method, or string)", default=None)
    parser.add_argument("--classes", help="Dump class list only (for APK)", action="store_true")
    parser.add_argument("--max-ins", help="Maximum instructions to disassemble (default: 10000)", type=int, default=10000)
    parser.add_argument("--sdk-path", help="Custom Android SDK path (for APK)", default=None)

    args = parser.parse_args()
    detect_and_disassemble(
        file_path=args.binary,
        output_dir=args.output,
        find_query=args.find,
        classes_only=args.classes,
        max_instructions=args.max_ins,
        sdk_root=args.sdk_path
    )


if __name__ == "__main__":
    main()
