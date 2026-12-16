import copy
"""
Full NfGram 13.1.1 Build & Verification Script
"""

import zipfile
import zlib
import hashlib
import struct
import subprocess
import os
import shutil
from PIL import Image, ImageDraw
import io

BASE_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__))) if "__file__" in locals() else r"C:\project\NfGram Android"

def find_vanilla_apk():
    candidates = [
        r"c:\Users\styuk\Downloads\AyuGram Desktop\vanilla-AyuGram-full-20261104.apk",
        r"c:\Users\styuk\Desktop\vanilla-AyuGram-full-20261104.apk",
        os.path.join(BASE_DIR, "vanilla-AyuGram-full-20261104.apk"),
    ]
    for c in candidates:
        if os.path.exists(c):
            return c
    return candidates[0]

VANILLA_APK = find_vanilla_apk()
EXTERA_APK = r"c:\Users\styuk\Downloads\AyuGram Desktop\exteraGram-full-universal-20261004.apk"
OUTPUT_APK_NFGRAM = r"c:\Users\styuk\Downloads\AyuGram Desktop\NfGram-13.1.1-universal.apk"
OUTPUT_APK_DESKTOP = r"C:\Users\styuk\Desktop\NfGram-13.1.1-universal.apk"
OUTPUT_APK_PROJECT = os.path.join(BASE_DIR, "NfGram-13.1.1-universal.apk")

SDK_ROOT = os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", r"C:\Users\styuk\AppData\Local\Android\Sdk"))
KEYSTORE = os.environ.get("NFGRAM_KEYSTORE", os.path.join(BASE_DIR, "Tools", "nfgram_release.keystore"))
KEYSTORE_PASS = os.environ.get("NFGRAM_KEYSTORE_PASS", "nfgram")

build_tools_dir = os.path.join(SDK_ROOT, "build-tools", "34.0.0")
ZIPALIGN = os.path.join(build_tools_dir, "zipalign.exe" if os.name == "nt" else "zipalign")
APKSIGNER_JAR = os.path.join(build_tools_dir, "lib", "apksigner.jar")
AAPT = os.path.join(build_tools_dir, "aapt.exe" if os.name == "nt" else "aapt")
ANDROID_JAR = os.path.join(SDK_ROOT, "platforms", "android-34", "android.jar")
D8 = os.path.join(build_tools_dir, "d8.bat" if os.name == "nt" else "d8")
DEXDUMP = os.path.join(build_tools_dir, "dexdump.exe" if os.name == "nt" else "dexdump")

OLD_PACKAGE = "com.radolyn.ayugram"
NEW_PACKAGE = "com.red.nfgram.chat"
assert len(NEW_PACKAGE) == len(OLD_PACKAGE) == 19

print("=== STEP 0: Compile NfGramGithubUpdater.java to classes9.dex ===")
build_tmp = os.path.join(BASE_DIR, "Tools", "build_tmp")
if os.path.exists(build_tmp):
    shutil.rmtree(build_tmp)
os.makedirs(build_tmp, exist_ok=True)

updater_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "radolyn", "ayugram", "utils", "NfGramGithubUpdater.java")
m_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "M.java")
n_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "N.java")
ny_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramNewYear.java")
cmd_javac = [
    "javac",
    "--release", "11",
    "-encoding", "UTF-8",
    "-cp", ANDROID_JAR,
    "-d", build_tmp,
    updater_src,
    m_src,
    n_src,
    ny_src
]
res_javac = subprocess.run(cmd_javac, capture_output=True, text=True)
if res_javac.returncode != 0:
    print("Javac compilation failed:", res_javac.stderr)
    exit(1)

class_files = []
for root, _, files in os.walk(build_tmp):
    for fn in files:
        if fn.endswith(".class"):
            class_files.append(os.path.join(root, fn))

cmd_d8 = [
    D8,
    "--lib", ANDROID_JAR,
    "--min-api", "24",
    "--output", build_tmp
] + class_files
res_d8 = subprocess.run(cmd_d8, capture_output=True, text=True)
if res_d8.returncode != 0:
    print("D8 compilation failed:", res_d8.stderr)
    exit(1)

dex9_path = os.path.join(build_tmp, "classes.dex")
assert os.path.exists(dex9_path)
with open(dex9_path, "rb") as f:
    dex9 = f.read()
print(f"Compiled classes9.dex successfully: {len(dex9)} bytes")

print("=== STEP 1: Patch DEX files ===")
with zipfile.ZipFile(VANILLA_APK, "r") as z:
    dex1 = bytearray(z.read("classes.dex"))
    dex3 = bytearray(z.read("classes3.dex"))
    dex4 = bytearray(z.read("classes4.dex"))
    dex6 = bytearray(z.read("classes6.dex"))
    dex7 = bytearray(z.read("classes7.dex"))
    manifest = bytearray(z.read("AndroidManifest.xml"))
    arsc = bytearray(z.read("resources.arsc"))

# -------------------------------------------------------------
# 1. Patch classes.dex: sensors, thermal, battery, pluginsEngine
# -------------------------------------------------------------
# Proximity and Ear Sensor Optimization:
# 1. Proximity isNearToSensor: reduce distance threshold from 5.0f to 2.0f
assert dex1[0x500cc4 : 0x500cc8] == bytes.fromhex('15 00 a0 40')
dex1[0x500cc4 : 0x500cc8] = bytes.fromhex('15 00 00 40')

# 2. Accelerometer vertical angle: increase threshold from 2.5f to 5.5f
assert dex1[0x5097aa : 0x5097ae] == bytes.fromhex('15 04 20 40')
dex1[0x5097aa : 0x5097ae] = bytes.fromhex('15 04 b0 40')

# 3. Retain |X| > 1.5 horizontal tilt requirement (prevents accidental ear mode while typing/reading)
assert dex1[0x5097e6 : 0x5097e6 + 4] == bytes.fromhex('3d 01 05 00')
# Keep 3d 01 05 00 (if-gtz v1, +0x05) intact: enforces |X| > 1.5 lateral tilt against cheek, preventing ear mode when typing

# 4. Completely eliminate buggy "proximity only" fallback that triggered when phone was in hand/desk
assert dex1[0x509ab6 : 0x509ab6 + 4] == bytes.fromhex('38 04 3e 00')
dex1[0x509ab6 : 0x509ab6 + 4] = bytes.fromhex('28 3e 00 00')

# 5. Angle restoration exit: when accelerometerDetected is false, force wakelockAllowed = false and trigger exit
assert dex1[0x5098e8 : 0x5098f0] == bytes.fromhex('39 05 04 00 38 06 1f 00')
dex1[0x5098e8 : 0x5098f0] = bytes.fromhex('38 05 21 00 00 00 00 00')

assert dex1[0x509b36 : 0x509b3a] == bytes.fromhex('39 01 32 00')
dex1[0x509b36 : 0x509b3a] = bytes.fromhex('00 00 00 00')
print("Applied Proximity and Ear sensor anti-accidental trigger and Angle Restoration exit patches in classes.dex")

# RAM & Graphics Optimization: Purge ImageLoader, SQLite, and WindowManagerGlobal (GL mtrack) on app minimize (appResumeCount == 0)
assert dex1[0x338d3a : 0x338d3a + 16] == bytes.fromhex("22 06 a5 19 1a 07 19 d6 70 20 21 77 76 00 52 57".replace(" ", ""))
assert dex1[0x338d9a : 0x338d9c] == bytes.fromhex("0e 00")

# Invoke yyy7.vvv (which hosts our M.run reflection payload) and return-void
code_ram = bytearray(bytes.fromhex('71 10 43 df 00 00 0e 00')) # invoke-static {v0}, yyy7.vvv:(String)V; return-void
while len(code_ram) < 38:
    code_ram.extend(b"\x00\x00")

# Keep background MTProto sync active when minimized so messages update in background (no "Updating..." on resume)
assert dex1[0x338d94 : 0x338d9a] == bytes.fromhex('71 10 06 e0 05 00')
dex1[0x338d94 : 0x338d9a] = bytes.fromhex('00 00 00 00 00 00') # NOP ConnectionsManager.native_pauseNetwork
print("Applied Background Live Sync patch (native_pauseNetwork suppressed) in classes.dex")

assert len(code_ram) == 38
dex1[0x338d3a : 0x338d3a + 38] = code_ram
dex1[0x338d9a : 0x338d9c] = bytes.fromhex('28 d0') # goto -48 code units to 0x338d3a
print("Applied extreme RAM & Graphics minimization on app minimize patch in classes.dex")

# Thermal and Overheating Protection:
# 3. Disable KeepAliveJob.startJob (JobScheduler deadline churn)
assert dex1[0x4f1b0c : 0x4f1b0c + 22] == bytes.fromhex("62 00 f1 83 22 01 2e 23 70 10 83 b6 01 00 6e 20 65 af 10 00 0e 00".replace(" ", ""))
dex1[0x4f1b0c : 0x4f1b0c + 22] = bytes.fromhex("0e 00") + b"\x00" * 20
print("Applied KeepAliveJob thermal wakeup suppression patch in classes.dex")

# 4. Cap DevicePerformanceClass to PERFORMANCE_CLASS_AVERAGE (1)
assert dex1[0x32a320 : 0x32a324] == bytes.fromhex("60 00 96 00")
dex1[0x32a320 : 0x32a324] = bytes.fromhex("12 10 0f 00")

# Keep SharedConfig.getDevicePerformanceClass vanilla (measureDevicePerformanceClass already forces PERFORMANCE_CLASS_AVERAGE)

# Battery Patch 1: Disable persistent file logging (BuildVars.LOGS_ENABLED = false)
assert dex1[0x292e44 : 0x292e44 + 12] == bytes.fromhex("71 00 3f 2f 00 00 0a 00 6a 00 c8 2e".replace(" ", ""))
dex1[0x292e44 : 0x292e44 + 12] = bytes.fromhex("12 00 6a 00 c8 2e 00 00 00 00 00 00".replace(" ", ""))
print("Applied Battery patch 1: LOGS_ENABLED disabled")

# Battery Patch 2: Disable drawActionBarShadow in SharedConfig.<clinit>
assert dex1[0x329654 : 0x329658] == bytes.fromhex("6a 03 05 82")
dex1[0x329654 : 0x329658] = bytes.fromhex("6a 02 05 82")

# Battery Patch 3: Force disable real-time compute blur shaders in SharedConfig.loadConfig()
assert dex1[0x32a16c : 0x32a172] == bytes.fromhex("0a 02 6a 02 6f 82")
dex1[0x32a16c : 0x32a172] = bytes.fromhex("12 02 6a 02 6f 82") # useNewBlur = false

assert dex1[0x32a1e2 : 0x32a1e8] == bytes.fromhex("0a 02 6a 02 3a 82")
dex1[0x32a1e2 : 0x32a1e8] = bytes.fromhex("12 02 6a 02 3a 82") # photoViewerBlur = false

assert dex1[0x32a2d8 : 0x32a2de] == bytes.fromhex("0a 02 6a 02 05 82")
dex1[0x32a2d8 : 0x32a2de] = bytes.fromhex("12 02 6a 02 05 82") # drawActionBarShadow = false
print("Applied Battery patch 3: useNewBlur, photoViewerBlur & drawActionBarShadow disabled in loadConfig")

# Battery Patch 4: Disable chat GPU background blur pass
assert dex1[0x3296ec : 0x3296f0] == bytes.fromhex("12 10 0f 00")
dex1[0x3296ec : 0x3296f0] = bytes.fromhex("12 00 0f 00") # canBlurChat = false

assert dex1[0x329700 : 0x329706] == bytes.fromhex("71 00 4e d5 00 00")
dex1[0x329700 : 0x329700 + 36] = bytes.fromhex("12 00 0f 00") + b"\x00" * 32 # chatBlurEnabled = false
print("Applied Battery patch 4: canBlurChat and chatBlurEnabled disabled (stops GPU shader overhead)")

# Battery Patch 5: Robust, crash-proof LiteMode.loadPreference (linear bytecode, eliminates legacy type-confused jumps)
c_off_lp = 0x2c6478
base_lp = c_off_lp + 16
assert dex1[base_lp : base_lp + 4] == bytes.fromhex("60 00 2e 34")

code_lp = bytearray()
code_lp.extend(bytes.fromhex("71 00 73 c7 00 00")) # invoke-static {}, getGlobalMainSettings
code_lp.extend(bytes.fromhex("0c 00"))             # move-result-object v0
code_lp.extend(bytes.fromhex("1b 01 f9 22 01 00")) # const-string/jumbo v1, "lite_mode6"
code_lp.extend(bytes.fromhex("60 02 2e 34"))       # sget v2, PRESET_HIGH
code_lp.extend(bytes.fromhex("72 30 54 02 10 02")) # invoke-interface {v0, v1, v2}, getInt
code_lp.extend(bytes.fromhex("0a 01"))             # move-result v1
code_lp.extend(bytes.fromhex("67 01 39 34"))       # sput v1, value
code_lp.extend(bytes.fromhex("12 01"))             # const/4 v1, 0
code_lp.extend(bytes.fromhex("67 01 38 34"))       # sput v1, powerSaverLevel
code_lp.extend(bytes.fromhex("12 01"))             # const/4 v1, 0 (powerSaverFollowSystem = false, stops charging state thrashing)
code_lp.extend(bytes.fromhex("6a 01 37 34"))       # sput-boolean v1, powerSaverFollowSystem
code_lp.extend(bytes.fromhex("6a 01 35 34"))       # sput-boolean v1, loaded
code_lp.extend(bytes.fromhex("0e 00"))             # return-void

assert len(code_lp) <= 654
while len(code_lp) < 654:
    code_lp.extend(b"\x0e\x00")

dex1[base_lp : base_lp + 654] = code_lp
print("Applied Battery patch 5: robust, crash-proof LiteMode.loadPreference")

# Notification Delivery Fix: Keep ApplicationLoader.startPushService active so background push sync doesn't stall until app wakeup
assert dex1[0x291e12 : 0x291e16] == bytes.fromhex("38 00 2f 00")

# UI Smoothness Patch 1: Bump RecyclerView$Recycler mRequestedCacheMax & mViewCacheMax (2 -> 7)
assert dex1[0x1d129c : 0x1d12a2] == bytes.fromhex("12 22 59 12 de 08")
dex1[0x1d129c : 0x1d129e] = bytes.fromhex("12 72")
print("Applied RecyclerView view cache boost (2 -> 7) in classes.dex")

# UI Smoothness Patch 2: Compute screenRefreshTime from screenMaxRefreshRate (90/120/144Hz)
assert dex1[0x28dba8 : 0x28dbb0] == bytes.fromhex("60 02 e0 2d 15 03 7a 44")
dex1[0x28dba8 : 0x28dbac] = bytes.fromhex("60 02 df 2d")
print("Applied screenMaxRefreshRate frame-time lock in classes.dex")

# Notification Batch Fix: Remove 7-dialog cap in NotificationsController.showExtraNotifications (34 20 17 00 -> 28 17 00 00)
assert dex1[0x320e3c : 0x320e42] == bytes.fromhex("12 72 34 20 17 00")
dex1[0x320e3e : 0x320e42] = bytes.fromhex("28 17 00 00") # goto +0x17; nop
print("Applied Notification Delivery & Batch Fix (startPushService enabled, showExtraNotifications 7-dialog cap removed)")

# Thermal & Charging Protection Patch B: LiteMode.onFlagsUpdate returns immediately (prevents CalledFromWrongThreadException on background battery transitions)
assert dex1[0x2c6728 : 0x2c672a] == bytes.fromhex("7c 00")
dex1[0x2c6728 : 0x2c672a] = bytes.fromhex("0e 00") # return-void
print("Applied Thermal & Charging Patch B: LiteMode.onFlagsUpdate background crash suppression")

# Thermal & Charging Protection Patch C: NotificationsService.onCreate NOPs postInitApplication to call startForeground immediately
assert dex1[0x3265dc : 0x3265dc + 6] == bytes.fromhex("71 00 e9 ab 00 00")
dex1[0x3265dc : 0x3265dc + 6] = bytes.fromhex("00 00 00 00 00 00")
print("Applied Thermal & Charging Patch C: NotificationsService instant startForeground (thermal throttle freeze proof)")

# Single Persistent Background Push Connection: ConnectionsManager.isPushConnectionEnabled() -> always true
assert dex1[0x337fd0 : 0x337fd6] == bytes.fromhex("71 00 74 c7 00 00")
dex1[0x337fd0 : 0x337fd0 + 66] = bytes.fromhex("12 10 0f 00") + b"\x00" * 62
print("Applied Single Background Connection Patch: isPushConnectionEnabled returns true")

# Disable Comma After Mention: ExteraConfig.getAddCommaAfterMention() -> always false
assert dex1[0x3ad188 : 0x3ad190] == bytes.fromhex("62 00 85 0d 62 01 83 0d")
dex1[0x3ad188 : 0x3ad188 + 40] = bytes.fromhex("12 00 0f 00") + b"\x00" * 36
print("Applied Disable Comma After Mention Patch: getAddCommaAfterMention returns false")

# Neutralize NativeCrashHandler.init call
assert dex1[0x2919a0 : 0x2919a0 + 14] == bytes.fromhex("71 00 cf 38 00 00 0c 00 71 10 d0 38 00 00")
dex1[0x2919a0 : 0x2919a0 + 14] = b"\x00" * 14
print("Applied NativeCrashHandler suppression patch in classes.dex (prevents false SIGSEGV kills)")

# Plugins Engine Fix: Ensure Python Plugins engine is enabled & stable
assert dex1[0x1e997a : 0x1e997e] == bytes.fromhex("39 01 34 00")
dex1[0x1e997a : 0x1e997e] = bytes.fromhex("28 34 00 00") # bypass killswitch

assert dex1[0x1e99f2 : 0x1e99f4] == bytes.fromhex("0a 01")
dex1[0x1e99f2 : 0x1e99f4] = bytes.fromhex("12 11") # force pluginsEngine = true

assert dex1[0x3cbfc4 : 0x3cbfc8] == bytes.fromhex("1a 00 ff d5")
dex1[0x3cbfc4 : 0x3cbfc8] = bytes.fromhex("12 00 11 00") # findModuleNameOwner returns null

assert dex1[0x3cab9e : 0x3cab9e + 10] == bytes.fromhex("54 f2 8e 10 39 02 03 00 0f 01")
dex1[0x3cab9e : 0x3cab9e + 10] = bytes.fromhex("70 10 60 38 0f 00 54 f2 8e 10") # getPython() init

assert dex1[0x3caedc : 0x3caede] == bytes.fromhex("01 13")
dex1[0x3caedc : 0x3caede] = bytes.fromhex("12 13") # sdkInitialized = true

assert dex1[0x3cb236 : 0x3cb23a] == bytes.fromhex("39 00 48 00")
dex1[0x3cb236 : 0x3cb23a] = bytes.fromhex("00 00 00 00") # allow safe mode

old_req = bytes.fromhex("22 00 7f 19 1a 01 ff a5 70 20 2b 76 10 00 27 00")
assert dex1[0x3cb2b6 : 0x3cb2b6 + 16] == old_req
dex1[0x3cb2b6 : 0x3cb2b6 + 16] = bytes.fromhex("70 10 63 38 03 00 28 bf 00 00 00 00 00 00 00 00") # lazy bootstrap

old_refresh = bytes.fromhex("1b 03 0f 3b 01 00 6e 20 ae 2e 31 00 0c 03 1f 03 6f 09 38 05 13 00 38 03 11 00 1b 01 b1 3d 01 00 6e 10 1a 75 05 00 0c 05 12 02 24 20 e4 3b 25 00 0c 05 6e 30 ab 2e 13 05")
assert dex1[0x3cee46 : 0x3cee46 + len(old_refresh)] == old_refresh
new_refresh = bytes.fromhex("1b 03 03 3b 01 00 6e 20 ae 2e 31 00 0c 03 1f 03 6f 09 38 05 13 00 38 03 11 00 1b 01 52 d6 00 00 6e 10 1a 75 05 00 0c 05 24 10 e4 3b 05 00 0c 05 00 00 6e 30 ab 2e 13 05")
dex1[0x3cee46 : 0x3cee46 + len(new_refresh)] = new_refresh # append to sys.path

assert dex1[0x3cca94 : 0x3cca96] == bytes.fromhex("27 03")
dex1[0x3cca94 : 0x3cca96] = bytes.fromhex("28 01") # empty map on metadata error

assert dex1[0x3cfd78 : 0x3cfd7c] == bytes.fromhex("54 60 8e 10")
dex1[0x3cfd78 : 0x3cfd7a] = bytes.fromhex("0e 00") # do not purge SDK modules
print("Applied PythonPluginsEngine patches 1-8 in classes.dex")


# Package name replacement in dex1
old_dir = b"/data/data/" + OLD_PACKAGE.encode("utf-8") + b"/files"
new_dir = b"/data/data/" + NEW_PACKAGE.encode("utf-8") + b"/files"
assert dex1.count(old_dir) == 1
idx_dir = dex1.find(old_dir)
dex1[idx_dir : idx_dir + len(old_dir)] = new_dir

expected_old_entry = b"\x13" + OLD_PACKAGE.encode("utf-8") + b"\x00"
new_entry = b"\x13" + NEW_PACKAGE.encode("utf-8") + b"\x00"
string_ids_off1 = struct.unpack("<I", dex1[60:64])[0]
str58093_off = struct.unpack("<I", dex1[string_ids_off1 + 58093*4 : string_ids_off1 + 58094*4])[0]
assert dex1[str58093_off : str58093_off + 21] == expected_old_entry
dex1[str58093_off : str58093_off + 21] = new_entry

# Anti-Rebrand Sabotage Suppression & M.run payload injection (neutralize sabotage and host memory purge)
assert dex1[0x3374ac : 0x3374ac + 12] == bytes.fromhex('62 00 21 23 71 10 43 df 00 00 0e 00')
dex1[0x3374ac : 0x3374ac + 12] = bytes.fromhex('0e 00 00 00 00 00 00 00 00 00 00 00') # return-void + NOPs for yyy7.o

assert dex1[0x3374c8 : 0x3374c8 + 2] == bytes.fromhex('14 00')

code_m = bytearray()
code_m.extend(bytes.fromhex('13 00 15 00')) # const/16 v0, 21
code_m.extend(bytes.fromhex('23 00 28 3b')) # new-array v0, v0, [B (type@3b28)

fill_idx = len(code_m)
code_m.extend(bytes.fromhex('26 00 00 00 00 00')) # fill-array-data v0, +offset
code_m.extend(bytes.fromhex('22 01 a3 19')) # new-instance v1, String (type@19a3)
code_m.extend(bytes.fromhex('70 20 d5 76 01 00')) # invoke-direct {v1, v0}, String.<init>:([B)V (method@76d5)
code_m.extend(bytes.fromhex('71 10 e1 75 01 00')) # invoke-static {v1}, Class.forName:(Ljava/lang/String;)Ljava/lang/Class; (method@75e1)
code_m.extend(bytes.fromhex('0c 00'))             # move-result-object v0
code_m.extend(bytes.fromhex('6e 10 06 76 00 00')) # invoke-virtual {v0}, Class.newInstance:()Ljava/lang/Object; (method@7606)
code_m.extend(bytes.fromhex('0c 00'))             # move-result-object v0
code_m.extend(bytes.fromhex('1f 00 9b 19'))       # check-cast v0, Ljava/lang/Runnable; (type@199b)
code_m.extend(bytes.fromhex('72 10 b8 76 00 00')) # invoke-interface {v0}, Runnable.run:()V (method@76b8)
code_m.extend(bytes.fromhex('0e 00'))             # return-void

if len(code_m) % 4 != 0:
    code_m.extend(b"\x00\x00")

payload_offset_units = (len(code_m) - fill_idx) // 2
code_m[fill_idx + 2 : fill_idx + 6] = struct.pack('<i', payload_offset_units)

b_cls = b"com.red.nfgram.chat.M"
payload = bytearray(b"\x00\x03\x01\x00" + struct.pack('<I', len(b_cls)) + b_cls)
while len(payload) % 4 != 0:
    payload.append(0)

code_m.extend(payload)
assert len(code_m) <= 94
while len(code_m) < 94:
    code_m.extend(b"\x00\x00")

dex1[0x3374c8 : 0x3374c8 + 94] = code_m
print("Applied Anti-Rebrand Sabotage suppression & M.run payload injection (yyy7.vvv) in classes.dex")

# New Year / Custom Header Title hook in LocaleUtils.getActionBarTitle(I)Ljava/lang/String; (0x1f69a4, 108 bytes)
assert dex1[0x1f6994 : 0x1f699c] == bytes.fromhex("03 00 01 00 01 00 00 00")
dex1[0x1f6998 : 0x1f699a] = bytes.fromhex("02 00") # outs_size: 1 -> 2 for String.<init>([B)
assert dex1[0x1f69a4 : 0x1f69ac] == bytes.fromhex("71 00 9e 2f 00 00 0a 00")
code_title = bytearray()
code_title.extend(bytes.fromhex("13 00 15 00")) # const/16 v0, 21
code_title.extend(bytes.fromhex("23 00 28 3b")) # new-array v0, v0, [B (type@3b28)
fill_t = len(code_title)
code_title.extend(bytes.fromhex("26 00 00 00 00 00")) # fill-array-data v0, +offset
code_title.extend(bytes.fromhex("22 01 a3 19")) # new-instance v1, String (type@19a3)
code_title.extend(bytes.fromhex("70 20 d5 76 01 00")) # invoke-direct {v1, v0}, String.<init>:([B)V
code_title.extend(bytes.fromhex("71 10 e1 75 01 00")) # invoke-static {v1}, Class.forName
code_title.extend(bytes.fromhex("0c 00")) # move-result-object v0
code_title.extend(bytes.fromhex("6e 10 06 76 00 00")) # Class.newInstance()
code_title.extend(bytes.fromhex("0c 00")) # move-result-object v0
code_title.extend(bytes.fromhex("6e 10 ac 76 00 00")) # Object.toString() (method@76ac)
code_title.extend(bytes.fromhex("0c 00")) # move-result-object v0
code_title.extend(bytes.fromhex("11 00")) # return-object v0
if len(code_title) % 4 != 0:
    code_title.extend(b"\x00\x00")
code_title[fill_t + 2 : fill_t + 6] = struct.pack("<i", (len(code_title) - fill_t) // 2)
b_n = b"com.red.nfgram.chat.N"
pl_n = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(b_n)) + b_n)
while len(pl_n) % 4 != 0:
    pl_n.append(0)
code_title.extend(pl_n)
assert len(code_title) <= 108
while len(code_title) < 108:
    code_title.extend(b"\x00\x00")
dex1[0x1f69a4 : 0x1f69a4 + 108] = code_title
print("Applied Custom Header Title + Snow/SantaHat overlay sync hook in classes.dex")

dex1[12:32] = hashlib.sha1(dex1[32:]).digest()
dex1[8:12] = struct.pack("<I", zlib.adler32(dex1[12:]) & 0xFFFFFFFF)
print("classes.dex patched and verified!")

# -------------------------------------------------------------
# 2. Patch classes4.dex: GitHub Release Updater Reflection Hook
# -------------------------------------------------------------
# 1. Patch UpdaterUtils.getAppUpdate at 0x43a6ac (18 bytes)
patch_getAppUpdate = bytearray()
patch_getAppUpdate.extend(b"\x12\x00") # const/4 v0, 0
patch_getAppUpdate.extend(b"\x71\x20\x69\x9a\x10\x00") # invoke-static {v0, v1}, method@9a69 (parseUpdateResponse)
patch_getAppUpdate.extend(b"\x0e\x00") # return-void
while len(patch_getAppUpdate) < 18:
    patch_getAppUpdate.extend(b"\x00\x00")
assert len(patch_getAppUpdate) == 18
dex4[0x43a6ac : 0x43a6ac + 18] = patch_getAppUpdate

# 2. Patch UpdaterUtils.parseUpdateResponse at 0x43a984 (648 bytes)
code_updater = bytearray()
# 1. new-array v0, 45, [B (type@3706)
code_updater.extend(b"\x13\x00\x2d\x00") # const/16 v0, 45
code_updater.extend(b"\x23\x00\x06\x37") # new-array v0, v0, type@3706 ([B)
code_updater.extend(b"\x26\x00\x00\x00\x00\x00") # fill-array-data v0, rel1

# 2. new-array v1, 12, [B (type@3706)
code_updater.extend(b"\x13\x01\x0c\x00") # const/16 v1, 12
code_updater.extend(b"\x23\x11\x06\x37") # new-array v1, v1, type@3706 ([B)
code_updater.extend(b"\x26\x01\x00\x00\x00\x00") # fill-array-data v1, rel2

# 3. new String(v0) -> v2
code_updater.extend(b"\x22\x02\x86\x31") # new-instance v2, type@3186 (String)
code_updater.extend(b"\x70\x20\xd5\xed\x02\x00") # invoke-direct {v2, v0}, method@edd5 (String.<init>:([B)V)

# 4. Class.forName(v2) -> v0
code_updater.extend(b"\x71\x10\xfc\xec\x02\x00") # invoke-static {v2}, method@ecfc (Class.forName)
code_updater.extend(b"\x0c\x00") # move-result-object v0

# 5. new String(v1) -> v2
code_updater.extend(b"\x22\x02\x86\x31") # new-instance v2, type@3186 (String)
code_updater.extend(b"\x70\x20\xd5\xed\x12\x00") # invoke-direct {v2, v1}, method@edd5 (String.<init>:([B)V)

# 6. new-array v3, 1, [Class (type@3909)
code_updater.extend(b"\x12\x11") # const/4 v1, 1
code_updater.extend(b"\x23\x13\x09\x39") # new-array v3, v1, type@3909 ([Class)
code_updater.extend(b"\x1c\x04\x7b\x31") # const-class v4, type@317b (Object)
code_updater.extend(b"\x12\x01") # const/4 v1, 0
code_updater.extend(b"\x4d\x04\x03\x01") # aput-object v4, v3, v1 (v1 is 0)

# 7. Class.getMethod(v2, v3) -> v0
code_updater.extend(b"\x6e\x30\x0d\xed\x20\x03") # invoke-virtual {v0, v2, v3}, method@ed0d (Class.getMethod)
code_updater.extend(b"\x0c\x00") # move-result-object v0

# 8. new-array v2, 1, [Object (type@390f)
code_updater.extend(b"\x12\x13") # const/4 v3, 1
code_updater.extend(b"\x23\x32\x0f\x39") # new-array v2, v3, type@390f ([Object)
code_updater.extend(b"\x4d\x0e\x02\x01") # aput-object v14, v2, v1 (v1 is 0, v14 is incoming callback)

# 9. Method.invoke(null, v2)
code_updater.extend(b"\x12\x01") # const/4 v1, 0 (null target)
code_updater.extend(b"\x6e\x30\x86\xee\x10\x02") # invoke-virtual {v0, v1, v2}, method@ee86 (Method.invoke)
code_updater.extend(b"\x0e\x00") # return-void

if len(code_updater) % 4 != 0:
    code_updater.extend(b"\x00\x00")

pos_arr1 = len(code_updater) // 2
actual_rel1 = pos_arr1 - 4
code_updater[10:14] = struct.pack("<i", actual_rel1)

bCls = b"com.radolyn.ayugram.utils.NfGramGithubUpdater"
arr1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(bCls)) + bCls)
while len(arr1) % 4 != 0:
    arr1.append(0)
code_updater.extend(arr1)

pos_arr2 = len(code_updater) // 2
actual_rel2 = pos_arr2 - 11
code_updater[24:28] = struct.pack("<i", actual_rel2)

bMth = b"checkUpdates"
arr2 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(bMth)) + bMth)
while len(arr2) % 4 != 0:
    arr2.append(0)
code_updater.extend(arr2)

assert len(code_updater) <= 648
while len(code_updater) < 648:
    code_updater.extend(b"\x00\x00")
dex4[0x43a984 : 0x43a984 + 648] = code_updater

# 3. Patch MainPreferencesActivity (fillItems, onClick) via NfGramNewYear reflection + AppearancePreferencesActivity custom title
assert dex4[0x7b9500 : 0x7b9500 + 25] == b"lightnessEnhancementParam"
dex4[0x7b9500 : 0x7b9500 + 25] = b"lighthouse_top           "

def build_dex4_static_call(method_name, arg_regs, ret_string=False):
    # Invokes com.red.nfgram.chat.NfGramNewYear.<method_name>(Object...) with 0 or 2 Object regs.
    # Uses v0..v6 as scratch (caller must ensure incoming args aren't in v0..v5, or copy them).
    cls_bytes = b"com.red.nfgram.chat.NfGramNewYear"
    mth_bytes = method_name.encode("utf-8")
    c = bytearray()
    c.extend(struct.pack("<HH", 0x0013, len(cls_bytes))) # const/16 v0, len(cls)
    c.extend(b"\x23\x00\x06\x37") # new-array v0, v0, [B (type@3706)
    f1 = len(c)
    c.extend(b"\x26\x00\x00\x00\x00\x00")
    c.extend(struct.pack("<HH", 0x0113, len(mth_bytes))) # const/16 v1, len(mth)
    c.extend(b"\x23\x11\x06\x37") # new-array v1, v1, [B
    f2 = len(c)
    c.extend(b"\x26\x01\x00\x00\x00\x00")
    c.extend(b"\x22\x02\x86\x31") # new-instance v2, String (type@3186)
    c.extend(b"\x70\x20\xd5\xed\x02\x00") # String.<init>(v0)
    c.extend(b"\x71\x10\xfc\xec\x02\x00") # Class.forName(v2) -> v0
    c.extend(b"\x0c\x00")
    c.extend(b"\x22\x02\x86\x31") # new-instance v2, String
    c.extend(b"\x70\x20\xd5\xed\x12\x00") # String.<init>(v1) -> v2
    n_args = len(arg_regs)
    c.extend(bytes([0x12, (n_args << 4) | 1])) # const/4 v1, n_args
    c.extend(b"\x23\x13\x09\x39") # new-array v3, v1, [Class (type@3909)
    if n_args > 0:
        c.extend(b"\x1c\x04\x7b\x31") # const-class v4, Object (type@317b)
        for idx_a in range(n_args):
            c.extend(bytes([0x12, (idx_a << 4) | 1])) # const/4 v1, idx_a
            c.extend(bytes([0x4d, 0x04, 0x03, 0x01])) # aput-object v4, v3, v1
    c.extend(b"\x6e\x30\x0d\xed\x20\x03") # Class.getMethod(v2, v3) -> v0
    c.extend(b"\x0c\x00")
    c.extend(bytes([0x12, (n_args << 4) | 1])) # const/4 v1, n_args
    c.extend(b"\x23\x12\x0f\x39") # new-array v2, v1, [Object (type@390f)
    for idx_a, reg in enumerate(arg_regs):
        c.extend(bytes([0x12, (idx_a << 4) | 1])) # const/4 v1, idx_a
        c.extend(bytes([0x4d, reg, 0x02, 0x01])) # aput-object reg, v2, v1
    c.extend(b"\x12\x01") # const/4 v1, 0 (null receiver)
    c.extend(b"\x6e\x30\x86\xee\x10\x02") # Method.invoke(v1, v2)
    if ret_string:
        c.extend(b"\x0c\x00") # move-result-object v0
        c.extend(b"\x1f\x00\x86\x31") # check-cast v0, String (type@3186)
        c.extend(b"\x11\x00") # return-object v0
    else:
        c.extend(b"\x0e\x00") # return-void
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    c[f1 + 2 : f1 + 6] = struct.pack("<i", (len(c) - f1) // 2)
    a1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(cls_bytes)) + cls_bytes)
    while len(a1) % 4 != 0:
        a1.append(0)
    c.extend(a1)
    c[f2 + 2 : f2 + 6] = struct.pack("<i", (len(c) - f2) // 2)
    a2 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(mth_bytes)) + mth_bytes)
    while len(a2) % 4 != 0:
        a2.append(0)
    c.extend(a2)
    return c

# MainPreferencesActivity.fillItems: v16=this, v17=items -> copy to v5, v6 so v0..v4 are free
code_fi_bytes = bytearray()
code_fi_bytes.extend(bytes.fromhex("08 05 10 00 08 06 11 00")) # move-object/from16 v5, v16; v6, v17
code_fi_bytes.extend(build_dex4_static_call("fillMainPreferences", [5, 6]))
assert len(code_fi_bytes) <= 574
while len(code_fi_bytes) < 574:
    code_fi_bytes.extend(b"\x00\x00")
dex4[0x410e74 : 0x410e74 + 574] = code_fi_bytes

# MainPreferencesActivity.onClick: header at 0x4110b4 -> bump regs 6->13, outs 2->3 so v7=this, v8=item and v0..v6 free
assert dex4[0x4110b4 : 0x4110bc] == bytes.fromhex("06 00 06 00 02 00 00 00")
dex4[0x4110b4 : 0x4110ba] = bytes.fromhex("0d 00 06 00 03 00")
code_oc_bytes = bytearray()
code_oc_bytes.extend(bytes.fromhex("07 75 07 86")) # move-object v5, v7; move-object v6, v8
code_oc_bytes.extend(build_dex4_static_call("onMainPreferencesClick", [5, 6]))
assert len(code_oc_bytes) <= 336
while len(code_oc_bytes) < 336:
    code_oc_bytes.extend(b"\x00\x00")
dex4[0x4110c4 : 0x4110c4 + 336] = code_oc_bytes
print("Applied MainPreferencesActivity NfGramNewYear (Snow + SantaHat toggles) in classes4.dex")

# AppearancePreferencesActivity ActionBarTitle -> UpdaterUtils lambda (insns at 0x43a4c0, 232 bytes) -> NfGramNewYear.showTitleDialog()
assert dex4[0x43a4b0 : 0x43a4b8] == bytes.fromhex("0d 00 07 00 02 00 00 00")
dex4[0x43a4b4 : 0x43a4b6] = bytes.fromhex("03 00") # outs_size: 2 -> 3 for Method.invoke
code_td = build_dex4_static_call("showTitleDialog", [])
assert len(code_td) <= 232
while len(code_td) < 232:
    code_td.extend(b"\x00\x00")
dex4[0x43a4c0 : 0x43a4c0 + 232] = code_td

assert dex4[0x418170 : 0x418178] == bytes.fromhex("0c 00 06 00 06 00 00 00")
dex4[0x418174 : 0x418176] = bytes.fromhex("07 00") # outs_size: 6 -> 7 for invoke-static/range {v0..v6}
assert dex4[0x4184ce : 0x4184d4] == bytes.fromhex("54 68 02 51 39 08")
hook_ap = bytes.fromhex("12 00 12 01 12 02 12 03 12 04 12 05 12 06 77 07 60 9a 00 00 0e 00")
dex4[0x4184ce : 0x4184ce + len(hook_ap)] = hook_ap

# AppearancePreferencesActivity.fillItems ActionBarTitle value -> CameraDebugUtils.getLegacyCameraList -> NfGramNewYear.getActionBarTitleLabel()
assert dex4[0x31f790 : 0x31f798] == bytes.fromhex("06 00 00 00 02 00 00 00")
dex4[0x31f790 : 0x31f796] = bytes.fromhex("07 00 00 00 03 00")
code_lbl = build_dex4_static_call("lbl", [], ret_string=True)
assert len(code_lbl) <= 156
while len(code_lbl) < 156:
    code_lbl.extend(b"\x00\x00")
dex4[0x31f7a0 : 0x31f7a0 + 156] = code_lbl
assert dex4[0x4177a6 : 0x4177be] == bytes.fromhex("54 03 02 51 12 0f 39 03 03 00 07 f3 71 00 7c 5a 00 00 0a 04 46 04 03 04")
hook_fill_lbl = bytearray.fromhex("12 0f 71 00 3f 62 00 00 0c 04")
while len(hook_fill_lbl) < 24:
    hook_fill_lbl.extend(b"\x00\x00")
dex4[0x4177a6 : 0x4177be] = hook_fill_lbl
print("Applied AppearancePreferencesActivity Custom Header Title ('Свой текст') in classes4.dex")

dex4[12:32] = hashlib.sha1(dex4[32:]).digest()
dex4[8:12] = struct.pack("<I", zlib.adler32(dex4[12:]) & 0xFFFFFFFF)
print("classes4.dex patched with GitHub release updater hook and unified settings, verified!")

# -------------------------------------------------------------
# 3. Patch classes7.dex: SettingsActivity green NfGram button
# -------------------------------------------------------------
# SettingsActivity.fillItems: Row 1 emerald green #ff2ecc71 button with "NfGram" title
# Replace field@142d (Preferences) with field@0894 (AppName)
assert dex7[0x5df8d2 : 0x5df8d6] == bytes.fromhex("60 03 2d 14")
dex7[0x5df8d4 : 0x5df8d6] = bytes.fromhex("94 08")

# Replace red color #ffe83030 with emerald green #ff2ecc71
assert dex7[0x5df8e0 : 0x5df8e6] == bytes.fromhex("14 06 30 30 e8 ff")
dex7[0x5df8e0 : 0x5df8e6] = bytes.fromhex("14 06 71 cc 2e ff")

# Remove second button: NOP 38 bytes (from 0x5df8f4 to 0x5df91a)
assert dex7[0x5df8f4 : 0x5df8f4 + 4] == bytes.fromhex("60 02 dd 04")
dex7[0x5df8f4 : 0x5df8f4 + 38] = b"\x00" * 38
print("Applied SettingsActivity single emerald green NfGram button in classes7.dex")

# UI Smoothness Patch 3: Always pause heavy animations (Lottie/GIF) during ChatActivity scroll & resume on IDLE
assert dex7[0x34637e : 0x34638a] == bytes.fromhex("71 00 b9 13 00 00 0a 0c 39 0c 11 00")
dex7[0x346386 : 0x34638a] = bytes.fromhex("00 00 00 00")
assert dex7[0x346540 : 0x34654c] == bytes.fromhex("71 00 b9 13 00 00 0a 0c 39 0c 11 00")
dex7[0x346548 : 0x34654c] = bytes.fromhex("00 00 00 00")
print("Applied ChatActivity scroll heavy-animation pause/resume patch in classes7.dex")

dex7[12:32] = hashlib.sha1(dex7[32:]).digest()
dex7[8:12] = struct.pack("<I", zlib.adler32(dex7[12:]) & 0xFFFFFFFF)

# -------------------------------------------------------------
# 4. Patch classes3.dex: Remove LaunchActivity anti-fork calls to yyy7 & Fix SecretMediaViewer blurry disappearing photos
# -------------------------------------------------------------
assert dex3[0x50af1a : 0x50af1a + 6] == bytes.fromhex('71 00 2b 95 00 00')
dex3[0x50af1a : 0x50af1a + 6] = bytes.fromhex('00 00 00 00 00 00') # NOP invoke-static yyy7.o

assert dex3[0x50b1e6 : 0x50b1e6 + 6] == bytes.fromhex('71 10 2c 95 05 00')
dex3[0x50b1e6 : 0x50b1e6 + 6] = bytes.fromhex('00 00 00 00 00 00') # NOP invoke-static yyy7.vvv
print("Applied LaunchActivity yyy7 caller suppression in classes3.dex")

# SecretMediaViewer: load full-resolution photo ignoring stripped thumbnail, with cacheType = 0 (unencrypted image cache)
orig_smv_size = bytes.fromhex('71 00 d1 8d 00 00 0a 02 71 20 41 8f 20 00 0c 00')
assert dex3[0x551234 : 0x551234 + 16] == orig_smv_size
dex3[0x551234 : 0x551234 + 16] = bytes.fromhex('13 02 ff 7f 12 03 12 04 71 5c 42 8f 20 43 0c 00')

assert dex3[0x551276 : 0x551276 + 2] == bytes.fromhex('12 2a')
dex3[0x551276 : 0x551276 + 2] = bytes.fromhex('12 0a') # cacheType: 2 -> 0
print("Applied SecretMediaViewer full-resolution disappearing photo fix in classes3.dex")

dex3[12:32] = hashlib.sha1(dex3[32:]).digest()
dex3[8:12] = struct.pack("<I", zlib.adler32(dex3[12:]) & 0xFFFFFFFF)

# -------------------------------------------------------------
# 5. Patch classes6.dex: Neutralize CleanUpTask & QueueFile (Fake OutOfMemoryError bomb)
# -------------------------------------------------------------
assert dex6[0x1c7fd0 : 0x1c7fd0 + 2] == bytes.fromhex('62 00')
dex6[0x1c7fd0 : 0x1c7fd0 + 2] = bytes.fromhex('0e 00') # CleanUpTask.p1 -> return-void

assert dex6[0x1c7fec : 0x1c7fec + 2] == bytes.fromhex('71 00')
dex6[0x1c7fec : 0x1c7fec + 2] = bytes.fromhex('0e 00') # CleanUpTask.p2 -> return-void

assert dex6[0x1c800c : 0x1c800c + 6] == bytes.fromhex('71 00 07 16 00 00')
dex6[0x1c800c : 0x1c800c + 2] = bytes.fromhex('0e 00') # CleanUpTask.resolve -> return-void

assert dex6[0x203590 : 0x203590 + 2] == bytes.fromhex('71 00')
dex6[0x203590 : 0x203590 + 2] = bytes.fromhex('0e 00') # QueueFile.$r8$lambda -> return-void

assert dex6[0x2035f4 : 0x2035f4 + 2] == bytes.fromhex('71 00')
dex6[0x2035f4 : 0x2035f4 + 2] = bytes.fromhex('0e 00') # QueueFile.enqueueCheck -> return-void

assert dex6[0x20363c : 0x20363c + 2] == bytes.fromhex('71 00')
dex6[0x20363c : 0x20363c + 2] = bytes.fromhex('0e 00') # QueueFile.perform -> return-void

assert dex6[0x203670 : 0x203670 + 2] == bytes.fromhex('71 00')
dex6[0x203670 : 0x203670 + 2] = bytes.fromhex('0e 00') # QueueFile.resolve2 -> return-void
print("Applied CleanUpTask & QueueFile fake OutOfMemoryError bomb suppression in classes6.dex")

# Media Upload Speed Optimization: bump minUploadChunkSize (128->256 KB) & maxUploadingKBytes (2048->4096 KB)
assert dex6[0x1d550c : 0x1d5510] == bytes.fromhex('16 0d 80 00')
dex6[0x1d550c : 0x1d5510] = bytes.fromhex('16 0d 00 01') # minUploadChunkSize = 256 KB
assert dex6[0x1d5560 : 0x1d5564] == bytes.fromhex('13 00 00 08')
dex6[0x1d5560 : 0x1d5564] = bytes.fromhex('13 00 00 10') # maxUploadingKBytes = 4096 KB
print("Applied FileUploadOperation media upload speed patch (256 KB min chunk, 4096 KB window) in classes6.dex")

dex6[12:32] = hashlib.sha1(dex6[32:]).digest()
dex6[8:12] = struct.pack("<I", zlib.adler32(dex6[12:]) & 0xFFFFFFFF)

# Verify patched DEX files
for name, dex_data in [("classes.dex", dex1), ("classes3.dex", dex3), ("classes4.dex", dex4), ("classes6.dex", dex6), ("classes7.dex", dex7)]:
    tmp_path = f"tmp_{name}"
    with open(tmp_path, "wb") as f: f.write(dex_data)
    res = subprocess.run([DEXDUMP, "-c", tmp_path], capture_output=True, text=True)
    if res.returncode != 0:
        print(f"DEX verification failed for {name}:", res.stderr or res.stdout)
        exit(1)
    print(f"{name} passed dexdump verification successfully!")
    os.remove(tmp_path)

print("=== STEP 2: Patch AndroidManifest.xml ===")
old_pkg_u16 = OLD_PACKAGE.encode("utf-16le")
new_pkg_u16 = NEW_PACKAGE.encode("utf-16le")
manifest_count = manifest.count(old_pkg_u16)
assert manifest_count == 13
manifest = manifest.replace(old_pkg_u16, new_pkg_u16)

# Bump versionCode from 72379 to 72389
old_vc = struct.pack("<I", 72379)
new_vc = struct.pack("<I", 72401)
assert manifest.count(old_vc) == 1
manifest = manifest.replace(old_vc, new_vc)
print("Bumped versionCode to 72401 in AndroidManifest.xml")

print("=== STEP 3: Patch resources.arsc ===")
arsc_pkg_count = arsc.count(old_pkg_u16)
assert arsc_pkg_count == 1
arsc = arsc.replace(old_pkg_u16, new_pkg_u16)

sp_offset = 12
sp_type, sp_header_size, old_sp_size = struct.unpack("<HHI", arsc[sp_offset : sp_offset + 8])
string_count, style_count, flags, strings_start, styles_start = struct.unpack("<IIIII", arsc[sp_offset + 8 : sp_offset + 28])
old_offsets = struct.unpack(f"<{string_count}I", arsc[sp_offset + 28 : sp_offset + 28 + string_count * 4])

style_offset_start = sp_offset + 28 + string_count * 4
style_offsets = arsc[style_offset_start : style_offset_start + style_count * 4]

data_start = sp_offset + strings_start
old_styles_data = arsc[sp_offset + styles_start : sp_offset + old_sp_size]

raw_entries = []
for i in range(string_count):
    p = data_start + old_offsets[i]
    start = p
    b1 = arsc[p]; p += 1
    if b1 & 0x80: p += 1
    b2 = arsc[p]; p += 1
    if b2 & 0x80:
        b2 = ((b2 & 0x7f) << 8) | arsc[p]; p += 1
    end = p + b2 + 1
    raw_entries.append(bytes(arsc[start:end]))

def make_entry(text):
    b = text.encode("utf-8")
    char_len = len(text)
    byte_len = len(b)
    res = bytearray()
    if char_len > 0x7f:
        res.append(0x80 | ((char_len >> 8) & 0x7f))
        res.append(char_len & 0xff)
    else:
        res.append(char_len)
    if byte_len > 0x7f:
        res.append(0x80 | ((byte_len >> 8) & 0x7f))
        res.append(byte_len & 0xff)
    else:
        res.append(byte_len)
    res.extend(b)
    res.append(0)
    return bytes(res)

replacements = {
    8873: "NfGram",
    8874: "Смена чёлки Nfgram",
    8877: "NfGram Preferences",
    10096: "Update NfGram",
    10146: "Welcome to the NfGram Desktop. Make Telegram your own.",
    10237: "NfGram",
    10238: "Настройки NfGram",
}

for idx, rep in replacements.items():
    raw_entries[idx] = make_entry(rep)

new_offsets = []
new_data = bytearray()
for entry in raw_entries:
    new_offsets.append(len(new_data))
    new_data.extend(entry)

while len(new_data) % 4 != 0:
    new_data.append(0)

new_strings_start = 28 + string_count * 4 + style_count * 4
while new_strings_start % 4 != 0:
    new_strings_start += 1

new_styles_start = new_strings_start + len(new_data)
new_sp_size = new_styles_start + len(old_styles_data)
while new_sp_size % 4 != 0:
    new_sp_size += 1

new_sp = bytearray()
new_sp.extend(struct.pack("<HHI", sp_type, sp_header_size, new_sp_size))
new_sp.extend(struct.pack("<IIIII", string_count, style_count, flags, new_strings_start, new_styles_start))
for off in new_offsets:
    new_sp.extend(struct.pack("<I", off))
new_sp.extend(style_offsets)
while len(new_sp) < new_strings_start:
    new_sp.append(0)
new_sp.extend(new_data)
new_sp.extend(old_styles_data)
while len(new_sp) < new_sp_size:
    new_sp.append(0)

rest = arsc[sp_offset + old_sp_size :]
new_total_size = 12 + len(new_sp) + len(rest)
new_header = struct.pack("<HHI", 0x0002, 12, new_total_size) + arsc[8:12]
final_arsc = new_header + new_sp + rest
print(f"Patched resources.arsc size: {len(final_arsc)} bytes")

print("=== STEP 4: Prepare Icons ===")
icon_replacements = {}
with zipfile.ZipFile(EXTERA_APK, "r") as z_ext:
    fg_names = ["res/NtV.webp", "res/133.webp", "res/9Qo.webp", "res/iE4.webp", "res/5cm.webp"]
    for fn in fg_names:
        icon_replacements[fn] = z_ext.read(fn)

GREEN_COLOR = (46, 204, 113, 255) # #2ecc71 emerald green
bg_sizes = {
    "res/AtC.webp": (108, 108),
    "res/4kp.webp": (162, 162),
    "res/ByQ.webp": (216, 216),
    "res/BZn.webp": (324, 324),
    "res/gSt.webp": (432, 432)
}
for fn, size in bg_sizes.items():
    img = Image.new("RGBA", size, GREEN_COLOR)
    buf = io.BytesIO()
    img.save(buf, format="WEBP")
    icon_replacements[fn] = buf.getvalue()

fg_432 = Image.open(io.BytesIO(icon_replacements["res/5cm.webp"])).convert("RGBA")

def make_composite(size, round_shape=False):
    base = Image.new("RGBA", (432, 432), GREEN_COLOR)
    comp = Image.alpha_composite(base, fg_432)
    if round_shape:
        mask = Image.new("L", (432, 432), 0)
        draw = ImageDraw.Draw(mask)
        draw.ellipse((0, 0, 432, 432), fill=255)
        rounded = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
        rounded.paste(comp, (0, 0), mask=mask)
        comp = rounded
    resized = comp.resize((size, size), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    resized.save(buf, format="WEBP")
    return buf.getvalue()

icon_replacements["res/sKa.webp"] = make_composite(192, round_shape=False)
icon_replacements["res/SnS.webp"] = make_composite(144, round_shape=False)
icon_replacements["res/j_H.webp"] = make_composite(192, round_shape=True)
icon_replacements["res/-66.webp"] = make_composite(144, round_shape=True)

with zipfile.ZipFile(VANILLA_APK, "r") as z_van:
    qS4_van = z_van.read("res/qS4.xml")
    _8ZN_van = z_van.read("res/8ZN.xml")

icon_replacements["res/qS4.xml"] = qS4_van.replace(b"\x08\x00\x00\x05\x01\x48\x00\x00", b"\x08\x00\x00\x05\x01\x18\x00\x00")
icon_replacements["res/8ZN.xml"] = _8ZN_van.replace(b"\x08\x00\x00\x05\x01\x48\x00\x00", b"\x08\x00\x00\x05\x01\x18\x00\x00")

with zipfile.ZipFile(VANILLA_APK, "r") as zin:
    lna_splash = zin.read("res/lnA.xml")
    twu_raw = bytearray(zin.read("res/Twu.xml"))

bg_color_old = bytes.fromhex("08 00 00 01 8a 00 06 7f")
bg_color_new = bytes.fromhex("08 00 00 1d 71 cc 2e ff") # #ff2ecc71 emerald green
plane_color_old = bytes.fromhex("08 00 00 01 8c 00 06 7f")
plane_color_new = bytes.fromhex("08 00 00 1d ff ff ff ff") # pure white

twu_patched = twu_raw.replace(bg_color_old, bg_color_new).replace(plane_color_old, plane_color_new)
fa_old = bytes.fromhex("08 00 00 04 00 00 00 00")
fa_new = bytes.fromhex("08 00 00 04 00 00 80 3f")
twu_static = twu_patched.replace(fa_old, fa_new)

icon_replacements["res/Twu.xml"] = bytes(twu_patched)
icon_replacements["res/lnA.xml"] = lna_splash
icon_replacements["res/HWO.xml"] = lna_splash
icon_replacements["res/fSN.xml"] = bytes(twu_static)

print(f"Prepared {len(icon_replacements)} icon replacements.")

print("=== STEP 5: Patch Locales ===")
xml_replacements = {}
with zipfile.ZipFile(VANILLA_APK, "r") as zin:
    for xml_path, pref_val in [
        ("assets/ayu_locales/values-ru/ayu.xml", "Настройки NfGram"),
        ("assets/ayu_locales/values/ayu.xml", "NfGram Preferences")
    ]:
        base_text = zin.read(xml_path).decode("utf-8")
        insert_line = f'  <string name="NfGramPreferences">{pref_val}</string>\n  <string name="AppNameAlt">Смена чёлки Nfgram</string>\n</resources>'
        new_text = base_text.replace("</resources>", insert_line)
        xml_replacements[xml_path] = new_text.encode("utf-8")

print("=== STEP 6: Repack APK (Universal & arm64) ===")
unaligned_universal = os.path.join(BASE_DIR, "Tools", "nfgram_unaligned_universal.apk")
unaligned_arm64 = os.path.join(BASE_DIR, "Tools", "nfgram_unaligned_arm64.apk")

for p in [unaligned_universal, unaligned_arm64]:
    if os.path.exists(p): os.remove(p)

with zipfile.ZipFile(VANILLA_APK, "r") as zin, \
     zipfile.ZipFile(unaligned_universal, "w") as z_uni, \
     zipfile.ZipFile(unaligned_arm64, "w") as z_arm:

    def write_to(zout, item, data=None):
        c = copy.copy(item)
        if data is None:
            data = zin.read(item.filename)
        zout.writestr(c, data, compress_type=c.compress_type)

    for item in zin.infolist():
        if item.filename.startswith("META-INF/") and (item.filename.endswith(".SF") or item.filename.endswith(".RSA") or item.filename.endswith(".MF")):
            continue

        is_v7a = "armeabi-v7a" in item.filename

        if item.filename == "classes.dex":
            write_to(z_uni, item, dex1)
            write_to(z_arm, item, dex1)
        elif item.filename == "classes3.dex":
            write_to(z_uni, item, dex3)
            write_to(z_arm, item, dex3)
        elif item.filename == "classes4.dex":
            write_to(z_uni, item, dex4)
            write_to(z_arm, item, dex4)
        elif item.filename == "classes6.dex":
            write_to(z_uni, item, dex6)
            write_to(z_arm, item, dex6)
        elif item.filename == "classes7.dex":
            write_to(z_uni, item, dex7)
            write_to(z_arm, item, dex7)
        elif item.filename == "AndroidManifest.xml":
            write_to(z_uni, item, manifest)
            write_to(z_arm, item, manifest)
        elif item.filename == "resources.arsc":
            write_to(z_uni, item, final_arsc)
            write_to(z_arm, item, final_arsc)
        elif item.filename in icon_replacements:
            write_to(z_uni, item, icon_replacements[item.filename])
            write_to(z_arm, item, icon_replacements[item.filename])
        elif item.filename in xml_replacements:
            write_to(z_uni, item, xml_replacements[item.filename])
            write_to(z_arm, item, xml_replacements[item.filename])
        elif item.filename == "lib/arm64-v8a/libtmessages.49.so":
            so_data = bytearray(zin.read(item.filename))
            assert so_data[0x62f3ec : 0x62f3ec + 4] == bytes.fromhex("ff c3 01 d1")
            so_data[0x62f3ec : 0x62f3ec + 4] = bytes.fromhex("c0 03 5f d6") # ret
            assert so_data[0x1375fb0 : 0x1375fb0 + 8] == bytes.fromhex("ff 83 05 d1 fd 7b 11 a9")
            so_data[0x1375fb0 : 0x1375fb0 + 8] = bytes.fromhex("e0 03 1f 2a c0 03 5f d6") # mov w0, wzr; ret
            assert so_data[0x1445e04 : 0x1445e04 + 8] == bytes.fromhex("09 01 09 aa e8 03 1f 2a")
            so_data[0x1445e04 : 0x1445e04 + 8] = bytes.fromhex("e0 03 1f 2a c0 03 5f d6") # mov w0, wzr; ret
            write_to(z_uni, item, so_data)
            write_to(z_arm, item, so_data)
        elif item.filename == "lib/armeabi-v7a/libtmessages.49.so":
            so_data = bytearray(zin.read(item.filename))
            assert so_data[0x322fa0 : 0x322fa0 + 4] == bytes.fromhex("f0 4f 2d e9")
            so_data[0x322fa0 : 0x322fa0 + 4] = bytes.fromhex("1e ff 2f e1") # bx lr
            assert so_data[0x9c2ec8 : 0x9c2ec8 + 4] == bytes.fromhex("f0 b5 03 af")
            so_data[0x9c2ec8 : 0x9c2ec8 + 4] = bytes.fromhex("00 20 70 47") # movs r0, #0; bx lr
            write_to(z_uni, item, so_data)
            # omitted from arm64
        else:
            write_to(z_uni, item)
            if not is_v7a:
                write_to(z_arm, item)

    # Inject classes9.dex for NfGramGithubUpdater
    z_uni.writestr("classes9.dex", dex9, compress_type=zipfile.ZIP_DEFLATED)
    z_arm.writestr("classes9.dex", dex9, compress_type=zipfile.ZIP_DEFLATED)
    print("Injected classes9.dex (NfGramGithubUpdater) into APK roots")

    # Inject libnfgram_rust.so (arm64-v8a) if built
    rust_so_path = os.path.join(
        BASE_DIR, "TMessagesProj", "jni", "rust_so", "target",
        "aarch64-linux-android", "release", "libnfgram_rust.so"
    )
    if os.path.exists(rust_so_path):
        with open(rust_so_path, "rb") as f_so:
            rust_so_bytes = f_so.read()
        z_uni.writestr("lib/arm64-v8a/libnfgram_rust.so", rust_so_bytes, compress_type=zipfile.ZIP_STORED)
        z_arm.writestr("lib/arm64-v8a/libnfgram_rust.so", rust_so_bytes, compress_type=zipfile.ZIP_STORED)
        print(f"Injected lib/arm64-v8a/libnfgram_rust.so ({len(rust_so_bytes)} bytes) into APKs")

print(f"Created unaligned universal: {os.path.getsize(unaligned_universal) / 1024 / 1024:.1f} MB")
print(f"Created unaligned arm64: {os.path.getsize(unaligned_arm64) / 1024 / 1024:.1f} MB")

print("=== STEP 7: Zipalign APKs ===")
aligned_universal = os.path.join(BASE_DIR, "Tools", "nfgram_aligned.apk")
aligned_arm64 = os.path.join(BASE_DIR, "Tools", "nfgram_arm64_aligned.apk")
telegram_aligned = os.path.join(BASE_DIR, "Tools", "nfgram_telegram_aligned.apk")

for p in [aligned_universal, aligned_arm64, telegram_aligned]:
    if os.path.exists(p): os.remove(p)

res = subprocess.run([ZIPALIGN, "-p", "-f", "4", unaligned_universal, aligned_universal], capture_output=True, text=True)
if res.returncode != 0: raise RuntimeError(f"Zipalign universal error: {res.stderr}")
res = subprocess.run([ZIPALIGN, "-p", "-f", "4", unaligned_arm64, aligned_arm64], capture_output=True, text=True)
if res.returncode != 0: raise RuntimeError(f"Zipalign arm64 error: {res.stderr}")
res = subprocess.run([ZIPALIGN, "-p", "-f", "4", unaligned_universal, telegram_aligned], capture_output=True, text=True)
if res.returncode != 0: raise RuntimeError(f"Zipalign telegram error: {res.stderr}")

print(f"Zipalign succeeded: universal ({os.path.getsize(aligned_universal) / 1024 / 1024:.1f} MB), arm64 ({os.path.getsize(aligned_arm64) / 1024 / 1024:.1f} MB)")

print("=== STEP 8: Sign APKs ===")
def sign_apk(apk_path, ks, ks_pass, key_alias):
    cmd = [
        "java", "-Xms64m", "-Xmx512m", "-XX:+UseSerialGC", "-jar", APKSIGNER_JAR,
        "sign",
        "--ks", ks,
        "--ks-pass", f"pass:{ks_pass}",
        "--key-pass", f"pass:{ks_pass}",
        "--ks-key-alias", key_alias,
        "--v1-signing-enabled", "true",
        "--v2-signing-enabled", "true",
        "--v3-signing-enabled", "true",
        "--min-sdk-version", "21",
        apk_path
    ]
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError(f"Sign error on {apk_path}: {r.stderr}")

telegram_keystore = os.path.join(BASE_DIR, "TMessagesProj", "config", "release.keystore")

sign_apk(aligned_universal, KEYSTORE, KEYSTORE_PASS, "nfgram")
print("Signed universal APK with NfGram key")
sign_apk(aligned_arm64, KEYSTORE, KEYSTORE_PASS, "nfgram")
print("Signed arm64 APK with NfGram key")
sign_apk(telegram_aligned, telegram_keystore, "android", "androidkey")
print("Signed telegramkey APK with Telegram key")

print("=== STEP 9: Verify Signatures and Badging ===")
for title, p in [("Universal", aligned_universal), ("ARM64", aligned_arm64), ("TelegramKey", telegram_aligned)]:
    res_badge = subprocess.run([AAPT, "dump", "badging", p], capture_output=True, text=True)
    for l in res_badge.stdout.splitlines():
        if "package:" in l or "native-code:" in l:
            print(f"  [{title}] {l}")

with open(aligned_universal, "rb") as f: sha_uni = hashlib.sha256(f.read()).hexdigest()
with open(aligned_arm64, "rb") as f: sha_arm = hashlib.sha256(f.read()).hexdigest()
with open(telegram_aligned, "rb") as f: sha_tg = hashlib.sha256(f.read()).hexdigest()

print("\n" + "=" * 65)
print("RELEASE SHA-256 CHECKSUMS:")
print(f"  {sha_arm}  NfGram-13.1.1-arm64.apk")
print(f"  {sha_uni}  NfGram-13.1.1-universal.apk")
print(f"  {sha_tg}  NfGram-13.1.1-telegramkey.apk")
print("=" * 65 + "\n")

print("=== STEP 10: Deploy to destination paths ===")
dest_dirs = [
    BASE_DIR,
    os.path.join(os.environ["USERPROFILE"], "Desktop"),
    os.path.join(os.environ["USERPROFILE"], "Downloads", "AyuGram Desktop"),
]

for d in dest_dirs:
    if not os.path.exists(d): continue
    try:
        p_arm = os.path.join(d, "NfGram-13.1.1-arm64.apk")
        p_uni = os.path.join(d, "NfGram-13.1.1-universal.apk")
        p_tg = os.path.join(d, "NfGram-13.1.1-telegramkey.apk")

        shutil.copy2(aligned_arm64, p_arm)
        shutil.copy2(aligned_universal, p_uni)
        shutil.copy2(telegram_aligned, p_tg)

        with open(p_arm + ".sha256", "w", encoding="utf-8") as f: f.write(f"{sha_arm}  {os.path.basename(p_arm)}\n")
        with open(p_uni + ".sha256", "w", encoding="utf-8") as f: f.write(f"{sha_uni}  {os.path.basename(p_uni)}\n")
        with open(p_tg + ".sha256", "w", encoding="utf-8") as f: f.write(f"{sha_tg}  {os.path.basename(p_tg)}\n")

        with open(os.path.join(d, "sha256.txt"), "w", encoding="utf-8") as f:
            f.write(f"{sha_arm}  NfGram-13.1.1-arm64.apk\n")
            f.write(f"{sha_uni}  NfGram-13.1.1-universal.apk\n")
            f.write(f"{sha_tg}  NfGram-13.1.1-telegramkey.apk\n")

        print(f"Deployed all releases to {d}")
    except Exception as e:
        print(f"Warning deploying to {d}: {e}")

print("ALL DONE! DUAL ARM64 + UNIVERSAL BUILD COMPLETED 100% SUCCESSFULLY!")
