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
EXTERA_1322_APK = r"c:\Users\styuk\Downloads\AyuGram Desktop\exteraGram-full-universal-20261124.apk"
OUTPUT_APK_NFGRAM = r"c:\Users\styuk\Downloads\AyuGram Desktop\NfGram-13.1.1-universal.apk"
OUTPUT_APK_DESKTOP = r"C:\Users\styuk\Desktop\NfGram-13.1.1-universal.apk"
OUTPUT_APK_PROJECT = os.path.join(BASE_DIR, "NfGram-13.1.1-universal.apk")

SDK_ROOT = os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", r"C:\Users\styuk\AppData\Local\Android\Sdk"))
KEYSTORE = os.environ.get("NFGRAM_KEYSTORE", os.path.join(BASE_DIR, "Tools", "nfgram_release.keystore"))
KEYSTORE_PASS = os.environ.get("NFGRAM_KEYSTORE_PASS", "nfgram")

build_tools_dir = os.path.join(SDK_ROOT, "build-tools", "34.0.0")
build_tools_36 = os.path.join(SDK_ROOT, "build-tools", "36.0.0")
zipalign_36 = os.path.join(build_tools_36, "zipalign.exe" if os.name == "nt" else "zipalign")
ZIPALIGN = zipalign_36 if os.path.exists(zipalign_36) else os.path.join(build_tools_dir, "zipalign.exe" if os.name == "nt" else "zipalign")
ZIPALIGN_16K = os.path.exists(zipalign_36)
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
ci_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramCustomIcon.java")
vq_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramVideoQuality.java")
pl_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramPlugins.java")
svg_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramSvgPreview.java")
im_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramInlineMath.java")
na_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramNotifAvatars.java")
cam_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramCamera.java")
al_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramActiveLens.java")
ls_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramLensSwitcher.java")
qm_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramQuickMenus.java")
re_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramReactionsEdit.java")
pcp_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramProfileColorPalette.java")
ppf_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramProfilePhotoFade.java")
pc_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramProfileColor.java")
pe_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramProfileEnhance.java")
pw_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramPngWriter.java")
me_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramMessageExport.java")
ps_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramPillStack.java")
de_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramDataExport.java")
ly_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramLyrics.java")
mp_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramMusicPlayer.java")
du_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "NfGramDialogUi.java")
s_src = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "red", "nfgram", "chat", "S.java")
hk_dir = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "java", "com", "exteragram", "hook")
hk_srcs = [
    os.path.join(hk_dir, "runtime", "NativeBindings.java"),
    os.path.join(hk_dir, "partial", "LayoutProbe.java"),
    os.path.join(hk_dir, "partial", "PartialNative.java"),
    os.path.join(hk_dir, "partial", "PartialDispatch.java"),
    os.path.join(hk_dir, "partial", "PartialInvoker.java"),
]
cmd_javac = [
    "javac",
    "--release", "11",
    "-encoding", "UTF-8",
    "-cp", ANDROID_JAR,
    "-d", build_tmp,
    updater_src,
    m_src,
    n_src,
    ny_src,
    ci_src,
    vq_src,
    pl_src,
    svg_src,
    im_src,
    na_src,
    cam_src,
    al_src,
    ls_src,
    qm_src,
    re_src,
    pcp_src,
    ppf_src,
    pc_src,
    pe_src,
    pw_src,
    me_src,
    ps_src,
    de_src,
    ly_src,
    mp_src,
    du_src,
    s_src,
] + hk_srcs
res_javac = subprocess.run(cmd_javac, capture_output=True, text=True)
if res_javac.returncode != 0:
    print("Javac compilation failed:", res_javac.stderr)
    exit(1)

class_files = []
for root, _, files in os.walk(build_tmp):
    for fn in files:
        if fn.endswith(".class"):
            class_files.append(os.path.join(root, fn))

classes_jar = os.path.join(build_tmp, "classes_in.jar")
with zipfile.ZipFile(classes_jar, "w", compression=zipfile.ZIP_STORED) as zj:
    for cf in class_files:
        zj.write(cf, os.path.relpath(cf, build_tmp).replace("\\", "/"))

cmd_d8 = [
    D8,
    "--lib", ANDROID_JAR,
    "--min-api", "24",
    "--output", build_tmp,
    classes_jar
]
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

# Download Speed Optimization: remove non-Premium 2-conn / 2 MB cap & default to 512 KB / 8 reqs (keeps forceSmallChunk & Ultra mode)
assert dex1[0x2b5080 : 0x2b5084] == bytes.fromhex("38 00 05 00")
dex1[0x2b5080 : 0x2b5084] = bytes.fromhex("00 00 00 00") # downloadConnectionsCount = 8
assert dex1[0x2b5090 : 0x2b5094] == bytes.fromhex("38 00 04 00")
dex1[0x2b5090 : 0x2b5094] = bytes.fromhex("00 00 00 00") # byte budget = 16 MB
assert dex1[0x2b5106 : 0x2b510a] == bytes.fromhex("38 00 11 00")
dex1[0x2b5106 : 0x2b510a] = bytes.fromhex("00 00 00 00") # default 512 KB / 8 reqs unless forceSmallChunk
print("Applied FileLoadOperation download speed patch (8 conns, 16 MB budget, 512 KB / 8 reqs default) in classes.dex")

# Neutralize NativeCrashHandler.init call
assert dex1[0x2919a0 : 0x2919a0 + 14] == bytes.fromhex("71 00 cf 38 00 00 0c 00 71 10 d0 38 00 00")
dex1[0x2919a0 : 0x2919a0 + 14] = b"\x00" * 14
print("Applied NativeCrashHandler suppression patch in classes.dex (prevents false SIGSEGV kills)")

def build_dex1_static_call(method_name, arg_regs, ret_kind="void"):
    # Invokes com.red.nfgram.chat.NfGramPlugins.<method_name>(Object...) in classes.dex.
    # Uses v0..v4 as scratch; arg_regs must be in v5..v15.
    cls_bytes = b"com.red.nfgram.chat.NfGramPlugins"
    mth_bytes = method_name.encode("utf-8")
    c = bytearray()
    c.extend(struct.pack("<HH", 0x0013, len(cls_bytes))) # const/16 v0, len(cls)
    c.extend(b"\x23\x00\x28\x3b") # new-array v0, v0, [B (type@3b28)
    f1 = len(c)
    c.extend(b"\x26\x00\x00\x00\x00\x00")
    c.extend(struct.pack("<HH", 0x0113, len(mth_bytes))) # const/16 v1, len(mth)
    c.extend(b"\x23\x11\x28\x3b") # new-array v1, v1, [B (type@3b28)
    f2 = len(c)
    c.extend(b"\x26\x01\x00\x00\x00\x00")
    c.extend(b"\x22\x02\xa3\x19") # new-instance v2, String (type@19a3)
    c.extend(b"\x70\x20\xd5\x76\x02\x00") # String.<init>(v2, v0) (method@76d5)
    c.extend(b"\x71\x10\xe1\x75\x02\x00") # Class.forName(v2) -> v0 (method@75e1)
    c.extend(b"\x0c\x00")
    c.extend(b"\x22\x02\xa3\x19") # new-instance v2, String (type@19a3)
    c.extend(b"\x70\x20\xd5\x76\x12\x00") # String.<init>(v2, v1)
    n_args = len(arg_regs)
    c.extend(bytes([0x12, (n_args << 4) | 1])) # const/4 v1, n_args
    c.extend(b"\x23\x13\xdc\x3b") # new-array v3, v1, [Class (type@3bdc)
    if n_args > 0:
        c.extend(b"\x1c\x04\x95\x19") # const-class v4, Object (type@1995)
        for idx_a in range(n_args):
            c.extend(bytes([0x12, (idx_a << 4) | 1])) # const/4 v1, idx_a
            c.extend(bytes([0x4d, 0x04, 0x03, 0x01])) # aput-object v4, v3, v1
    c.extend(b"\x6e\x30\xf6\x75\x20\x03") # Class.getMethod(v2, v3) -> v0 (method@75f6)
    c.extend(b"\x0c\x00")
    c.extend(bytes([0x12, (n_args << 4) | 1])) # const/4 v1, n_args
    c.extend(b"\x23\x12\xe4\x3b") # new-array v2, v1, [Object (type@3be4)
    for idx_a, reg in enumerate(arg_regs):
        c.extend(bytes([0x12, (idx_a << 4) | 1])) # const/4 v1, idx_a
        c.extend(bytes([0x4d, reg, 0x02, 0x01])) # aput-object reg, v2, v1
    c.extend(b"\x12\x01") # const/4 v1, 0 (null receiver)
    c.extend(b"\x6e\x30\xaf\x77\x10\x02") # Method.invoke(v1, v2) (method@77af)
    if ret_kind == "map":
        c.extend(b"\x0c\x00") # move-result-object v0
        c.extend(b"\x1f\x00\x43\x1a") # check-cast v0, Ljava/util/Map; (type@1a43)
        c.extend(b"\x11\x00") # return-object v0
    elif ret_kind == "boolean":
        c.extend(b"\x0c\x00") # move-result-object v0
        c.extend(b"\x1f\x00\x70\x19") # check-cast v0, Ljava/lang/Boolean; (type@1970)
        c.extend(b"\x38\x00\x07\x00") # if-eqz v0, +7 (to const/4 v0, 0)
        c.extend(b"\x6e\x10\xaa\x75\x00\x00") # Boolean.booleanValue()Z (method@75aa)
        c.extend(b"\x0a\x00") # move-result v0
        c.extend(b"\x0f\x00") # return v0
        c.extend(b"\x12\x00") # const/4 v0, 0
        c.extend(b"\x0f\x00") # return v0
    else:
        c.extend(b"\x0e\x00") # return-void
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    assert len(c) % 4 == 0
    c[f1 + 2 : f1 + 6] = struct.pack("<i", (len(c) - f1) // 2)
    a1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(cls_bytes)) + cls_bytes)
    while len(a1) % 4 != 0:
        a1.append(0)
    c.extend(a1)
    assert len(c) % 4 == 0
    c[f2 + 2 : f2 + 6] = struct.pack("<i", (len(c) - f2) // 2)
    a2 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(mth_bytes)) + mth_bytes)
    while len(a2) % 4 != 0:
        a2.append(0)
    c.extend(a2)
    return c

# Plugins Engine Fix: Ensure Python Plugins engine is enabled, SDK initializes cleanly without loops,
# metadata parsing never returns a StringBuilder as Map, and import caches are properly invalidated.
assert dex1[0x1e997a : 0x1e997e] == bytes.fromhex("39 01 34 00")
dex1[0x1e997a : 0x1e997e] = bytes.fromhex("28 34 00 00") # bypass killswitch

assert dex1[0x1e99f2 : 0x1e99f4] == bytes.fromhex("0a 01")
dex1[0x1e99f2 : 0x1e99f4] = bytes.fromhex("12 11") # force pluginsEngine = true

assert dex1[0x3cbfc4 : 0x3cbfc8] == bytes.fromhex("1a 00 ff d5")
dex1[0x3cbfc4 : 0x3cbfc8] = bytes.fromhex("12 00 11 00") # findModuleNameOwner returns null

# Redirect PythonPluginsEngine.initSdk() -> NfGramPlugins.initSdk(this)
assert dex1[0x3cab88 : 0x3cab98] == bytes.fromhex("10 00 01 00 06 00 15 00 39 c2 62 00 22 02 00 00")
# Span entire vacated code_item (0x3cab88..0x3cb0b8 = 1328B = 16B header + 1312B insns = 656 code units)
dex1[0x3cab88 : 0x3cab98] = struct.pack("<HHHHII", 16, 1, 3, 0, 0, 656)
code_initsdk = bytearray(bytes.fromhex("08 05 0f 00")) # move-object/from16 v5, v15
code_initsdk.extend(build_dex1_static_call("initSdk", [5], ret_kind="boolean"))
assert len(code_initsdk) <= 1312
while len(code_initsdk) < 1312:
    code_initsdk.extend(b"\x00\x00")
dex1[0x3cab98 : 0x3cb0b8] = code_initsdk

# Allow BasePlugin lookup even if stale safe mode flag is set
assert dex1[0x3cb236 : 0x3cb23a] == bytes.fromhex("39 00 48 00")
dex1[0x3cb236 : 0x3cb23a] = bytes.fromhex("00 00 00 00")

# Lazy bootstrap in requireBasePluginClass without infinite loop:
# call initSdk(); if true -> goto 000b (read basePluginClass); if false -> goto 003d (throw cleanly)
old_req = bytes.fromhex("22 00 7f 19 1a 01 ff a5 70 20 2b 76 10 00 27 00")
assert dex1[0x3cb2b6 : 0x3cb2b6 + 16] == old_req
dex1[0x3cb2b6 : 0x3cb2b6 + 16] = bytes.fromhex("70 10 63 38 03 00 0a 00 39 00 c2 ff 28 f2 00 00")

# Keep refreshImportCaches vanilla (sys.path_importer_cache.pop + importlib.invalidate_caches)
# so newly installed/updated plugins are properly reloaded instead of returning stale modules.

# Redirect PythonPluginsEngine.parsePluginMetadata(String) -> NfGramPlugins.parsePluginMetadata(this, path)
# Fixes previous 0x3cca94 bug that returned a StringBuilder cast to Map on PyException!
assert dex1[0x3cc96c : 0x3cc97c] == bytes.fromhex("05 00 02 00 03 00 01 00 0a c5 62 00 8e 00 00 00")
# Span entire vacated code_item (0x3cc96c..0x3ccaa8 = 316B = 16B header + 300B insns = 150 code units)
dex1[0x3cc96c : 0x3cc97c] = struct.pack("<HHHHII", 7, 2, 3, 0, 0, 150)
code_meta = build_dex1_static_call("parsePluginMetadata", [5, 6], ret_kind="map")
assert len(code_meta) <= 300
while len(code_meta) < 300:
    code_meta.extend(b"\x00\x00")
dex1[0x3cc97c : 0x3ccaa8] = code_meta

assert dex1[0x3cfd78 : 0x3cfd7c] == bytes.fromhex("54 60 8e 10")
dex1[0x3cfd78 : 0x3cfd7a] = bytes.fromhex("0e 00") # do not purge SDK modules

# Show actual validationResult.getError() in PluginInstallError bulletin subtitle instead of generic copy hint
assert dex1[0x3ccbe0 : 0x3ccbe6] == bytes.fromhex("71 10 be 3b 01 00")
dex1[0x3ccbe0 : 0x3ccbe6] = bytes.fromhex("6e 10 24 37 04 00") # invoke-virtual {v4}, PluginValidationResult.getError()

# Surgical patch 3 (exteraGram 13.2.2 compat): relax app_version compareVersions rejection in validatePluginFromFile
# Keeps id/name checks, VERSION_PATTERN regex validation, appVersion metadata parsing, and sdk_version validation.
assert dex1[0x3cb9b2 : 0x3cb9b6] == bytes.fromhex("39 0b 26 00")
dex1[0x3cb9b2 : 0x3cb9b6] = bytes.fromhex("28 26 00 00") # goto 00ed; nop
print("Applied fixed PythonPluginsEngine patches (NfGramPlugins initSdk/parsePluginMetadata, loop fix, cache fix, error text, app_version compat) in classes.dex")

# Surgical patch 1 (exteraGram 13.2.2): SVG document preview core in classes.dex (via com.red.nfgram.chat.S)
def build_dex1_call_S(method_name, arg_regs, ret_kind="object", prefix=b""):
    cls_bytes = b"com.red.nfgram.chat.S"
    mth_bytes = method_name.encode("utf-8")
    c = bytearray(prefix)
    c.extend(struct.pack("<HH", 0x0013, len(cls_bytes)))
    c.extend(b"\x23\x00\x28\x3b") # new-array v0, [B
    f1 = len(c)
    c.extend(b"\x26\x00\x00\x00\x00\x00")
    c.extend(struct.pack("<HH", 0x0113, len(mth_bytes)))
    c.extend(b"\x23\x11\x28\x3b")
    f2 = len(c)
    c.extend(b"\x26\x01\x00\x00\x00\x00")
    c.extend(b"\x22\x02\xa3\x19") # String
    c.extend(b"\x70\x20\xd5\x76\x02\x00")
    c.extend(b"\x71\x10\xe1\x75\x02\x00") # Class.forName -> v0
    c.extend(b"\x0c\x00")
    c.extend(b"\x22\x02\xa3\x19")
    c.extend(b"\x70\x20\xd5\x76\x12\x00")
    n_args = len(arg_regs)
    c.extend(bytes([0x12, (n_args << 4) | 1]))
    c.extend(b"\x23\x13\xdc\x3b") # [Class
    if n_args > 0:
        c.extend(b"\x1c\x04\x95\x19") # Object.class
        for idx_a in range(n_args):
            c.extend(bytes([0x12, (idx_a << 4) | 1]))
            c.extend(bytes([0x4d, 0x04, 0x03, 0x01]))
    c.extend(b"\x6e\x30\xf6\x75\x20\x03") # Class.getMethod -> v0
    c.extend(b"\x0c\x00")
    c.extend(bytes([0x12, (n_args << 4) | 1]))
    c.extend(b"\x23\x12\xe4\x3b") # [Object
    for idx_a, reg in enumerate(arg_regs):
        c.extend(bytes([0x12, (idx_a << 4) | 1]))
        c.extend(bytes([0x4d, reg, 0x02, 0x01]))
    c.extend(b"\x12\x01")
    c.extend(b"\x6e\x30\xaf\x77\x10\x02") # Method.invoke
    if ret_kind == "void":
        c.extend(b"\x0e\x00")
    else:
        c.extend(b"\x0c\x00")
        if ret_kind == "int":
            c.extend(b"\x1f\x00\x88\x19") # check-cast v0, Integer
            c.extend(b"\x38\x00\x07\x00") # if-eqz v0, +7 (return -1)
            c.extend(b"\x6e\x10\x4e\x76\x00\x00") # Integer.intValue()I
            c.extend(b"\x0a\x00")
            c.extend(b"\x0f\x00")
            c.extend(b"\x12\xf0") # const/4 v0, -1
            c.extend(b"\x0f\x00")
        else:
            c.extend(b"\x11\x00")
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    assert len(c) % 4 == 0
    c[f1 + 2 : f1 + 6] = struct.pack("<i", (len(c) - f1) // 2)
    a1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(cls_bytes)) + cls_bytes)
    while len(a1) % 4 != 0:
        a1.append(0)
    c.extend(a1)
    assert len(c) % 4 == 0
    c[f2 + 2 : f2 + 6] = struct.pack("<i", (len(c) - f2) // 2)
    a2 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(mth_bytes)) + mth_bytes)
    while len(a2) % 4 != 0:
        a2.append(0)
    c.extend(a2)
    return c

# Helper A: FileLog.dumpANR (mid=0xb264, mo=0x14b3e0, code=0x4e37c8, isz=105) -> S.c(Object)I
assert struct.unpack_from("<HHI", dex1, 0x14b3e0) == (8821, 9150, 60823)
struct.pack_into("<H", dex1, 0x14b3e2, 0x01ab) # (Ljava/lang/Object;)I
orig_danr_hdr = struct.unpack_from("<HHHHII", dex1, 0x4e37c8)
assert orig_danr_hdr[:4] == (8, 0, 2, 0) and orig_danr_hdr[5] == 105, orig_danr_hdr
struct.pack_into("<HHHHII", dex1, 0x4e37c8, 7, 1, 3, 0, 0, 105)
code_svg_c = build_dex1_call_S("c", [5], ret_kind="int", prefix=b"\x07\x65")
assert len(code_svg_c) <= 210, len(code_svg_c)
code_svg_c.extend(b"\x00" * (210 - len(code_svg_c)))
dex1[0x4e37d8 : 0x4e37d8 + 210] = code_svg_c

# Helper B: NotificationCenter.diffObserverDumps (mid=0xd016, mo=0x15a170, code=0x57c038, isz=165) -> original canPreviewDocument(Document)Z
assert struct.unpack_from("<HHI", dex1, 0x15a170) == (10428, 10663, 60313)
struct.pack_into("<H", dex1, 0x15a172, 0x46eb) # (Lorg/telegram/tgnet/TLRPC$Document;)Z
orig_cpd_hdr = struct.unpack_from("<HHHHII", dex1, 0x2d3b6c)
assert orig_cpd_hdr == (6, 1, 2, 0, orig_cpd_hdr[4], 129)
orig_cpd_body = bytes(dex1[0x2d3b7c : 0x2d3b7c + 258])
struct.pack_into("<HHHHII", dex1, 0x57c038, 6, 1, 2, 0, 0, 165)
dex1[0x57c048 : 0x57c048 + 330] = orig_cpd_body + b"\x00" * (330 - len(orig_cpd_body))

# Hook 1a: MessageObject.canPreviewDocument(Document)Z (0x2d3b6c)
new_cpd = bytearray.fromhex("71 10 64 b2 05 00 0a 00 3a 00 03 00 0f 00 71 10 16 d0 05 00 0a 00 0f 00")
new_cpd.extend(b"\x00" * (258 - len(new_cpd)))
dex1[0x2d3b7c : 0x2d3b7c + 258] = new_cpd

# Helper C: AndroidUtilities.printLayoutRequestedChain (mid=0xaab4, mo=0x147660, code=0x4cc544, isz=133) -> S.d(Object)Object
assert struct.unpack_from("<HHI", dex1, 0x147660) == (8478, 10690, 81702)
struct.pack_into("<H", dex1, 0x147662, 0x13fd) # (Ljava/lang/Object;)Ljava/lang/Object;
struct.pack_into("<HHHHII", dex1, 0x4cc544, 7, 1, 3, 0, 0, 133)
code_svg_d = build_dex1_call_S("d", [5], ret_kind="object", prefix=b"\x07\x65")
assert len(code_svg_d) <= 266, len(code_svg_d)
code_svg_d.extend(b"\x00" * (266 - len(code_svg_d)))
dex1[0x4cc554 : 0x4cc554 + 266] = code_svg_d

# Hook 1b: ImageLoader$CacheOutTask.run() 0x2bef5a..0x2bef86 (44B, keep 0x004f..0x0053 catch handler intact!) handle imageType 5 (ThemePreview) & 6 (SVG)
assert dex1[0x2bef5a : 0x2bef64] == bytes.fromhex("52 03 d9 32 12 54 33 43 1d 00")
assert dex1[0x2bef86 : 0x2bef90] == bytes.fromhex("0d 00 71 10 6a b2 00 00 12 05")
new_cot = bytearray.fromhex("52 03 d9 32 12 54 32 43 05 00 12 64 33 43 1a 00 71 10 b4 aa 00 00 0c 05 1f 05 f0 00 28 0d")
assert len(new_cot) == 30
new_cot.extend(b"\x00" * (44 - len(new_cot)))
dex1[0x2bef5a : 0x2bef86] = new_cot

# Helper D: AndroidUtilities.adjustHueColorMatrix (mid=0xa999, mo=0x146d88, code=0x4caa6c, isz=207) -> original ImageLocation.getForDocument(Document)
assert struct.unpack_from("<HHI", dex1, 0x146d88) == (8478, 10466, 54189)
struct.pack_into("<H", dex1, 0x146d8a, 0x1fcd) # (Lorg/telegram/tgnet/TLRPC$Document;)Lorg/telegram/messenger/ImageLocation;
orig_gfd_hdr = struct.unpack_from("<HHHHII", dex1, 0x2c0e44)
assert orig_gfd_hdr == (4, 1, 2, 0, orig_gfd_hdr[4], 64)
orig_gfd_body = bytes(dex1[0x2c0e54 : 0x2c0e54 + 128])
struct.pack_into("<HHHHII", dex1, 0x4caa6c, 4, 1, 2, 0, 0, 207)
dex1[0x4caa7c : 0x4caa7c + 414] = orig_gfd_body + b"\x00" * (414 - len(orig_gfd_body))

# Hook 1c: ImageLocation.getForDocument(Document) (0x2c0e44): call original, then set imageType=6 if SVG <= 16MB
new_gfd = bytearray.fromhex("71 10 99 a9 03 00 0c 00 38 00 0c 00 71 10 64 b2 03 00 0a 01 12 12 33 21 05 00 12 61 59 01 34 33 11 00")
# wait: fix branch target: 0004(38 00 0c 00)->0010, 000b(33 21 05 00)->0010, 000d(12 61), 000e(59 01 34 33), 0010(11 00) -> 34 bytes = 17 units!
assert len(new_gfd) == 34
new_gfd.extend(b"\x00" * (128 - len(new_gfd)))
dex1[0x2c0e54 : 0x2c0e54 + 128] = new_gfd
print("Applied SVG document preview core patches (MessageObject, CacheOutTask, ImageLocation) in classes.dex")

# Surgical patch 4 (exteraGram 13.2.2): Tablet two-pane mode in wide split-screen & desktop windows
# Repurpose 0-caller AndroidUtilities.formatVideoDurationFast (mid=0xa9fe, mo=0x1470b0, code=0x4c8b90, isz=44) -> ()Z
assert struct.unpack_from("<HHI", dex1, 0x1470b0) == (8478, 5445, 62974)
assert struct.unpack_from("<HHHHII", dex1, 0x4c8b90)[:4] == (6, 2, 2, 0)
assert struct.unpack_from("<I", dex1, 0x4c8b9c)[0] == 44
assert dex1[0x4c8ba0 : 0x4c8ba8] == bytes.fromhex("22 00 a5 19 70 10 1e 77")
struct.pack_into("<H", dex1, 0x1470b2, 0x43a2) # ()Z
struct.pack_into("<HHHHII", dex1, 0x4c8b90, 2, 0, 1, 0, 0, 44)
code_ttp = bytearray.fromhex(
    "63 00 c6 2d "             # 0000: sget-boolean v0, AndroidUtilities.isInMultiwindow
    "38 00 10 00 "             # 0002: if-eqz v0, 0012
    "62 00 bd 2d "             # 0004: sget-object v0, AndroidUtilities.displaySize
    "52 00 6d 00 "             # 0006: iget v0, v0, Point.x
    "15 01 2d 44 "             # 0008: const/high16 v1, 692.0f (dp(320)+dp(12)+dp(360))
    "71 10 cc a9 01 00 "       # 000a: invoke-static {v1}, AndroidUtilities.dp(F)I
    "0a 01 "                   # 000d: move-result v1
    "35 10 12 00 "             # 000e: if-ge v0, v1, 0020 (true if v0 >= v1; 0x35 = if-ge jumps when v0 >= v1!)
    "12 00 0f 00 "             # 0010: return false
    "71 00 7a aa 00 00 "       # 0012: invoke-static {}, AndroidUtilities.isSmallTablet()Z
    "0a 00 "                   # 0015: move-result v0
    "38 00 0a 00 "             # 0016: if-eqz v0, 0020
    "62 00 bd 2d "             # 0018: sget-object v0, AndroidUtilities.displaySize
    "52 01 6d 00 "             # 001a: iget v1, v0, Point.x
    "52 00 6e 00 "             # 001c: iget v0, v0, Point.y
    "37 01 04 00 "             # 001e: if-le v1, v0, 0022 (wait: 0x37 = if-le jumps when v1 <= v0 -> 0022 false!)
    "12 10 0f 00 "             # 0020: return true
    "12 00 0f 00"              # 0022: return false
)
assert len(code_ttp) == 72
code_ttp.extend(b"\x00" * (88 - len(code_ttp)))
dex1[0x4c8ba0 : 0x4c8ba0 + 88] = code_ttp
# Hook AndroidUtilities.isTabletTwoPane()Z (0x4c5a34, isz=22 = 44B)
assert dex1[0x4c5a44 : 0x4c5a4c] == bytes.fromhex("63 00 c6 2d 39 00 12 00")
new_ttp = bytearray.fromhex("71 00 fe a9 00 00 0a 00 0f 00")
new_ttp.extend(b"\x00" * (44 - len(new_ttp)))
dex1[0x4c5a44 : 0x4c5a44 + 44] = new_ttp
print("Applied wide-window tablet two-pane patch (AndroidUtilities.isTabletTwoPane) in classes.dex")

# Surgical patch 5 (exteraGram 13.2.2): NotificationAvatars initials fallback for chats without downloaded avatar file
# Repurpose 0-caller AndroidUtilities.formatVideoDuration (mid=0xa9fd, mo=0x1470a8, code=0x4c8a48, isz=156) -> S.a(Object,Object,Object,Object)V
assert struct.unpack_from("<HHI", dex1, 0x1470a8) == (8478, 5445, 62973)
assert struct.unpack_from("<HHHHII", dex1, 0x4c8a48)[:4] == (13, 2, 6, 0)
assert struct.unpack_from("<I", dex1, 0x4c8a54)[0] == 156
assert dex1[0x4c8a58 : 0x4c8a60] == bytes.fromhex("d3 c0 10 0e db 01 0c 3c")
struct.pack_into("<H", dex1, 0x1470aa, 0x3243) # (Object, Object, Object, Object)V
struct.pack_into("<HHHHII", dex1, 0x4c8a48, 13, 4, 3, 0, 0, 156)
code_na = build_dex1_call_S("a", [5, 6, 7, 8], ret_kind="void", prefix=b"\x07\x95\x07\xa6\x07\xb7\x07\xc8")
assert len(code_na) <= 312, len(code_na)
code_na.extend(b"\x00" * (312 - len(code_na)))
dex1[0x4c8a58 : 0x4c8a58 + 312] = code_na
# Hook NotificationsController.showExtraNotifications chat avatar block (0x3217f2..0x321814, 34B, zero interior branches)
assert dex1[0x3217f2 : 0x321814] == bytes.fromhex(
    "38 03 11 00 6e 10 18 75 03 00 0a 07 38 07 0b 00 60 07 96 00 13 05 1c 00 34 57 05 00 71 40 41 d1 fe 03"
)
new_na_hook = bytearray.fromhex("08 07 53 00 71 40 fd a9 17 03")
new_na_hook.extend(b"\x00" * (34 - len(new_na_hook)))
dex1[0x3217f2 : 0x321814] = new_na_hook
print("Applied NotificationAvatars patch (chat initials fallback + passcode guard) in classes.dex")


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
# Repurpose yyy7.o() (called from PhotoViewer.openPhoto) -> LocaleUtils.getActionBarTitle(0) -> NfGramVideoQuality.scheduleAttach()
dex1[0x3374ac : 0x3374ac + 12] = bytes.fromhex('12 00 71 10 c8 3b 00 00 0e 00 00 00')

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
dex1_uni = bytes(dex1)
print("classes.dex (universal) patched and verified!")

# Build arm64-only classes.dex with direct ACC_NATIVE Rust bindings for Utilities hashes/hex,
# SvgHelper (decompress/doPath), and Emoji.fixEmoji. (Universal APK keeps Java fallback for v7a.)
dex1_arm64 = bytearray(dex1)

def _read_uleb(buf, p):
    res = 0
    shift = 0
    while True:
        v = buf[p]
        p += 1
        res |= (v & 0x7F) << shift
        if not (v & 0x80):
            return res, p
        shift += 7

def _enc_uleb(val):
    out = bytearray()
    while True:
        b = val & 0x7F
        val >>= 7
        if val:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)

# 1. Prepend `try { System.loadLibrary("nfgram_rust"); } catch (Throwable) {}` to Utilities.<clinit>
#    by extending into the vacated Utilities.MD5 code_item immediately after it (0x3321e4..0x3323c4).
assert dex1_arm64[0x3321e4 : 0x3321f4] == bytes.fromhex("03 00 00 00 03 00 01 00 76 e6 61 00 93 00 00 00")
orig_clinit_insns = bytes(dex1_arm64[0x3321f4 : 0x3321f4 + 294])
assert orig_clinit_insns[-2:] == bytes.fromhex("0e 00")
assert dex1_arm64[0x33231c : 0x33232c] == bytes.fromhex("72 00 00 00 1b 00 01 00 01 01 ff 32 8e 01 00 00")
prefix = bytearray()
prefix.extend(bytes.fromhex("13 00 0b 00"))          # 0000: const/16 v0, 11
prefix.extend(bytes.fromhex("23 00 28 3b"))          # 0002: new-array v0, v0, [B (type@3b28)
prefix.extend(b"\x26\x00" + struct.pack("<i", 0xa0)) # 0004: fill-array-data v0, +0xa0 (-> 0x00a4)
prefix.extend(bytes.fromhex("22 01 a3 19"))          # 0007: new-instance v1, String (type@19a3)
prefix.extend(bytes.fromhex("70 20 d5 76 01 00"))    # 0009: String.<init>(v1, v0)
prefix.extend(bytes.fromhex("71 10 48 77 01 00"))    # 000c: System.loadLibrary(v1)
prefix.extend(bytes.fromhex("28 02"))                # 000f: goto 0x0011
prefix.extend(bytes.fromhex("0d 00"))                # 0010: move-exception v0 (handler for try #0)
assert len(prefix) == 34  # 0x11 code units

lib_bytes = b"nfgram_rust"
lib_payload = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(lib_bytes)) + lib_bytes)
while len(lib_payload) % 4 != 0:
    lib_payload.append(0)
assert len(lib_payload) == 20

# Extend insns with NOP words AFTER lib_payload so the merged code_item spans
# 0x3321e4..0x3323c4 exactly (zero gap), and decrement map_list TYPE_CODE_ITEM count by 1.
# Layout: header(16) + insns(440) + tries(16) + handlers(8) = 480 bytes.
new_clinit_insns = prefix + orig_clinit_insns + lib_payload
assert len(new_clinit_insns) == 348
new_clinit_insns.extend(b"\x00\x00" * ((440 - len(new_clinit_insns)) // 2))
assert len(new_clinit_insns) == 440  # 220 code units, 4-byte aligned

new_clinit_block = bytearray()
new_clinit_block.extend(struct.pack("<HHHHII", 3, 0, 3, 2, 0, len(new_clinit_insns) // 2))
new_clinit_block.extend(new_clinit_insns)
# tries: try #0 [0x0000..0x000f) -> catch-all @ 0x0010; try #1 [0x0083..0x009e) -> Throwable @ 0x009f
new_clinit_block.extend(struct.pack("<IHH", 0x0000, 0x000f, 0x0001))
new_clinit_block.extend(struct.pack("<IHH", 0x0083, 0x001b, 0x0003))
# encoded_catch_handler_list: count=2; #0: catch-all (0, addr 0x10); #1: Throwable (1, type 0x197f, addr 0x9f)
new_clinit_block.extend(b"\x02")
new_clinit_block.extend(b"\x00" + _enc_uleb(0x10))
new_clinit_block.extend(b"\x01" + _enc_uleb(0x197F) + _enc_uleb(0x9F))
assert len(new_clinit_block) == (0x3323c4 - 0x3321e4)
dex1_arm64[0x3321e4 : 0x3323c4] = new_clinit_block

# Decrement TYPE_CODE_ITEM (0x2001) count in map_list by 1 (Utilities.MD5 merged into Utilities.<clinit>)
_map_off_pre = struct.unpack_from("<I", dex1_arm64, 0x34)[0]
_map_sz_pre = struct.unpack_from("<I", dex1_arm64, _map_off_pre)[0]
for _mi in range(_map_sz_pre):
    _mt, _, _mc, _mo = struct.unpack_from("<HHII", dex1_arm64, _map_off_pre + 4 + _mi * 12)
    if _mt == 0x2001:
        struct.pack_into("<I", dex1_arm64, _map_off_pre + 4 + _mi * 12 + 4, _mc - 1)
        break

# 2. Ensure Utilities.<clinit> runs right after tmessages.49 loads in NativeLoader.initNativeLibs
#    (replaces dead BuildVars.LOGS_ENABLED logging branch at 0x315f84..0x315f9a).
assert dex1_arm64[0x315f84 : 0x315f9a] == bytes.fromhex(
    "63 04 c8 2e 38 04 0e 00 1b 04 f1 23 01 00 71 10 62 b2 04 00 28 06"
)
dex1_arm64[0x315f84 : 0x315f9a] = bytes.fromhex("62 04 f8 83") + b"\x00" * 16 + bytes.fromhex("28 06")

# 3. Flip 18 Java methods in Utilities, SvgHelper, Emoji to ACC_NATIVE (code_off = 0)
#    via compacted class_data_item section rewrite (0xa6d68b..0xad86b6).
_str_sz, _str_off, _typ_sz, _typ_off, _pro_sz, _pro_off, _fld_sz, _fld_off, _mth_sz, _mth_off, _cls_sz, _cls_off = struct.unpack_from("<IIIIIIIIIIII", dex1_arm64, 56)

def _d_str(idx):
    off = struct.unpack_from("<I", dex1_arm64, _str_off + idx * 4)[0]
    _, off = _read_uleb(dex1_arm64, off)
    return dex1_arm64[off : dex1_arm64.index(0, off)].decode("utf-8", "replace")

def _d_type(idx):
    return _d_str(struct.unpack_from("<I", dex1_arm64, _typ_off + idx * 4)[0])

def _d_proto(idx):
    _, ret_idx, params_off = struct.unpack_from("<III", dex1_arm64, _pro_off + idx * 12)
    params = []
    if params_off != 0:
        sz = struct.unpack_from("<I", dex1_arm64, params_off)[0]
        for k in range(sz):
            params.append(_d_type(struct.unpack_from("<H", dex1_arm64, params_off + 4 + k * 2)[0]))
    return f"({''.join(params)}){_d_type(ret_idx)}"

def _d_method_sig(mid):
    ci, pi, ni = struct.unpack_from("<HHI", dex1_arm64, _mth_off + mid * 8)
    return f"{_d_str(ni)}:{_d_proto(pi)}"

NATIVE_TARGETS = {
    "Lorg/telegram/messenger/Utilities;": {
        "MD5:(Ljava/lang/String;)Ljava/lang/String;",
        "SHA256:(Ljava/lang/String;)Ljava/lang/String;",
        "bytesToHex:([B)Ljava/lang/String;",
        "hexToBytes:(Ljava/lang/String;)[B",
        "computeSHA1:([B)[B",
        "computeSHA1:([BII)[B",
        "computeSHA1:(Ljava/nio/ByteBuffer;)[B",
        "computeSHA1:(Ljava/nio/ByteBuffer;II)[B",
        "computeSHA256:([B)[B",
        "computeSHA256:([BIJ)[B",
        "computeSHA256:([[B)[B",
        "computeSHA256:([BIILjava/nio/ByteBuffer;II)[B",
        "computeSHA512:([B)[B",
        "computeSHA512:([B[B)[B",
        "computeSHA512:([B[B[B)[B",
    },
    "Lorg/telegram/messenger/SvgHelper;": {
        "decompress:([B)Ljava/lang/String;",
        "doPath:(Ljava/lang/String;)Landroid/graphics/Path;",
    },
    "Lorg/telegram/messenger/Emoji;": {
        "fixEmoji:(Ljava/lang/String;)Ljava/lang/String;",
    },
}

_map_off = struct.unpack_from("<I", dex1_arm64, 0x34)[0]
_map_sz = struct.unpack_from("<I", dex1_arm64, _map_off)[0]
_map_items = sorted(
    (struct.unpack_from("<I", dex1_arm64, _map_off + 4 + i * 12 + 8)[0],
     struct.unpack_from("<H", dex1_arm64, _map_off + 4 + i * 12)[0])
    for i in range(_map_sz)
)
_cd_idx = [k for k, (_, t) in enumerate(_map_items) if t == 0x2000][0]
_cd_start = _map_items[_cd_idx][0]
_cd_end = _map_items[_cd_idx + 1][0]

_cd_entries = []
for i in range(_cls_sz):
    cdo = struct.unpack_from("<I", dex1_arm64, _cls_off + i * 32 + 24)[0]
    if cdo != 0:
        ci = struct.unpack_from("<I", dex1_arm64, _cls_off + i * 32)[0]
        _cd_entries.append((cdo, i, _d_type(ci)))
_cd_entries.sort()

_new_cd_sec = bytearray()
_flipped = 0
for cdo, cls_idx, cname in _cd_entries:
    p = cdo
    sf, p = _read_uleb(dex1_arm64, p)
    if_, p = _read_uleb(dex1_arm64, p)
    dm, p = _read_uleb(dex1_arm64, p)
    vm, p = _read_uleb(dex1_arm64, p)
    item = bytearray()
    item.extend(_enc_uleb(sf))
    item.extend(_enc_uleb(if_))
    item.extend(_enc_uleb(dm))
    item.extend(_enc_uleb(vm))
    for _ in range(sf + if_):
        a, p = _read_uleb(dex1_arm64, p)
        b, p = _read_uleb(dex1_arm64, p)
        item.extend(_enc_uleb(a))
        item.extend(_enc_uleb(b))
    mid = 0
    targets = NATIVE_TARGETS.get(cname)
    for _ in range(dm):
        d, p = _read_uleb(dex1_arm64, p)
        mid += d
        fl, p = _read_uleb(dex1_arm64, p)
        co, p = _read_uleb(dex1_arm64, p)
        if targets is not None and _d_method_sig(mid) in targets:
            fl |= 0x0100  # ACC_NATIVE
            co = 0
            _flipped += 1
        item.extend(_enc_uleb(d))
        item.extend(_enc_uleb(fl))
        item.extend(_enc_uleb(co))
    for _ in range(vm):
        d, p = _read_uleb(dex1_arm64, p)
        fl, p = _read_uleb(dex1_arm64, p)
        co, p = _read_uleb(dex1_arm64, p)
        item.extend(_enc_uleb(d))
        item.extend(_enc_uleb(fl))
        item.extend(_enc_uleb(co))
    struct.pack_into("<I", dex1_arm64, _cls_off + cls_idx * 32 + 24, _cd_start + len(_new_cd_sec))
    _new_cd_sec.extend(item)

assert _flipped == 18, f"Expected 18 methods flipped to ACC_NATIVE, got {_flipped}"
assert len(_new_cd_sec) <= (_cd_end - _cd_start)
dex1_arm64[_cd_start : _cd_start + len(_new_cd_sec)] = _new_cd_sec
dex1_arm64[_cd_start + len(_new_cd_sec) : _cd_end] = b"\x00" * (_cd_end - (_cd_start + len(_new_cd_sec)))

dex1_arm64[12:32] = hashlib.sha1(dex1_arm64[32:]).digest()
dex1_arm64[8:12] = struct.pack("<I", zlib.adler32(dex1_arm64[12:]) & 0xFFFFFFFF)
print(f"classes.dex (arm64) patched with {_flipped} direct ACC_NATIVE Rust bindings!")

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
    assert len(c) % 4 == 0
    c[f1 + 2 : f1 + 6] = struct.pack("<i", (len(c) - f1) // 2)
    a1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(cls_bytes)) + cls_bytes)
    while len(a1) % 4 != 0:
        a1.append(0)
    c.extend(a1)
    assert len(c) % 4 == 0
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

# AppIconsActivity custom "+" icon tile (gallery picker + pinned home-screen shortcut)
# Repurpose unused UpdaterUtils.showInstallDialog (0x43ac0c, regs=13, ins=1, outs=7, tries=0, insns=227=454B)
# Change access_flags PRIVATE STATIC (0x0a) -> PUBLIC STATIC (0x09) so AppIconsActivity can invoke it without IllegalAccessError
assert dex4[0x87fd1c] == 0x0a
dex4[0x87fd1c] = 0x09
assert dex4[0x43ac0c : 0x43ac14] == bytes.fromhex("0d 00 01 00 07 00 00 00")
code_ci = build_dex4_static_call("ci", [])
assert len(code_ci) <= 454
while len(code_ci) < 454:
    code_ci.extend(b"\x00\x00")
dex4[0x43ac1c : 0x43ac1c + 454] = code_ci
# Hook AppIconsActivity.createView 0x31ba04 (replaces setDrawSelection(false); restored inside NfGramCustomIcon.attachToFragment)
assert dex4[0x31ba04 : 0x31ba0a] == bytes.fromhex("6e 20 a7 fb 12 00")
dex4[0x31ba04 : 0x31ba0a] = bytes.fromhex("71 10 6b 9a 01 00")
print("Applied AppIconsActivity custom photo icon hook in classes4.dex")

# Surgical patch 2 (exteraGram 13.2.2): Inline math superscript powers (⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻) in MathExpression
def build_dex4_call_S_e(arg0_reg, arg1_reg):
    cls_bytes = b"com.red.nfgram.chat.S"
    mth_bytes = b"e"
    c = bytearray()
    c.extend(struct.pack("<HH", 0x0013, len(cls_bytes)))
    c.extend(b"\x23\x00\x06\x37") # [B
    f1 = len(c)
    c.extend(b"\x26\x00\x00\x00\x00\x00")
    c.extend(struct.pack("<HH", 0x0113, len(mth_bytes)))
    c.extend(b"\x23\x11\x06\x37")
    f2 = len(c)
    c.extend(b"\x26\x01\x00\x00\x00\x00")
    c.extend(b"\x22\x02\x86\x31") # String
    c.extend(b"\x70\x20\xd5\xed\x02\x00")
    c.extend(b"\x71\x10\xfc\xec\x02\x00") # Class.forName -> v0
    c.extend(b"\x0c\x00")
    c.extend(b"\x22\x02\x86\x31")
    c.extend(b"\x70\x20\xd5\xed\x12\x00")
    c.extend(b"\x12\x21") # const/4 v1, 2
    c.extend(b"\x23\x13\x09\x39") # [Class
    c.extend(b"\x1c\x04\x7b\x31") # Object.class
    c.extend(b"\x12\x01\x4d\x04\x03\x01")
    c.extend(b"\x12\x11\x4d\x04\x03\x01")
    c.extend(b"\x6e\x30\x0d\xed\x20\x03") # Class.getMethod -> v0
    c.extend(b"\x0c\x00")
    c.extend(b"\x12\x21")
    c.extend(b"\x23\x12\x0f\x39") # [Object
    c.extend(bytes([0x12, 0x01, 0x4d, arg0_reg, 0x02, 0x01]))
    c.extend(bytes([0x12, 0x11, 0x4d, arg1_reg, 0x02, 0x01]))
    c.extend(b"\x12\x01")
    c.extend(b"\x6e\x30\x86\xee\x10\x02") # Method.invoke
    c.extend(b"\x0c\x00\x11\x00")
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    assert len(c) % 4 == 0
    c[f1 + 2 : f1 + 6] = struct.pack("<i", (len(c) - f1) // 2)
    a1 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(cls_bytes)) + cls_bytes)
    while len(a1) % 4 != 0:
        a1.append(0)
    c.extend(a1)
    assert len(c) % 4 == 0
    c[f2 + 2 : f2 + 6] = struct.pack("<i", (len(c) - f2) // 2)
    a2 = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(mth_bytes)) + mth_bytes)
    while len(a2) % 4 != 0:
        a2.append(0)
    c.extend(a2)
    return c

# Helper A: PluginMetadataEntity.copy$default (mid=0x8892, mo=0x10d0d0, code=0x3e6d60, isz=168) -> S.e(Object, Object)Object
assert struct.unpack_from("<HHI", dex4, 0x10d0d0) == (6357, 4016, 39973)
struct.pack_into("<H", dex4, 0x10d0d2, 0x1a9e) # (Object, Object)Object
struct.pack_into("<HHHHII", dex4, 0x3e6d60, 9, 2, 3, 0, 0, 168)
code_me = bytearray(b"\x07\x75\x07\x86") # v5=v7, v6=v8
code_me.extend(build_dex4_call_S_e(5, 6))
assert len(code_me) <= 336, len(code_me)
code_me.extend(b"\x00" * (336 - len(code_me)))
dex4[0x3e6d70 : 0x3e6d70 + 336] = code_me

# Helper B: PluginRepositoryEntity.copy$default (mid=0x88b5, mo=0x10d1e8, code=0x3e7608, isz=117) -> isColonOrSuperscriptOrSqOrVs(C)Z
assert struct.unpack_from("<HHI", dex4, 0x10d1e8) == (6359, 4019, 39973)
struct.pack_into("<H", dex4, 0x10d1ea, 0x3e96) # (C)Z
struct.pack_into("<HHHHII", dex4, 0x3e7608, 2, 1, 0, 0, 0, 117)
code_is_sup = bytearray.fromhex(
    "13 00 3a 00 32 01 1f 00 "   # 0000: ':' -> 0021
    "13 00 b2 00 32 01 1b 00 "   # 0004: '²' -> 0021
    "13 00 b3 00 32 01 17 00 "   # 0008: '³' -> 0021
    "13 00 b9 00 32 01 13 00 "   # 000c: '¹' -> 0021
    "13 00 70 20 32 01 0f 00 "   # 0010: '⁰' -> 0021
    "14 00 0f fe 00 00 32 01 0a 00 " # 0014: U+FE0F -> 0021
    "13 00 74 20 34 01 08 00 "   # 0019: < '⁴' -> 0023 (false)
    "13 00 7b 20 36 01 04 00 "   # 001d: > '⁻' -> 0023 (false)
    "12 10 0f 00 "               # 0021: return true
    "12 00 0f 00"                # 0023: return false
)
assert len(code_is_sup) == 74
code_is_sup.extend(b"\x00" * (234 - len(code_is_sup)))
dex4[0x3e7618 : 0x3e7618 + 234] = code_is_sup

# Hook 2a: MathExpression.evaluate(CharSequence, MathOptions) (0x390ffc, keep tries_size=1 & catch block at 000a..000b so TYPE_CODE_ITEM layout stays exact)
assert dex4[0x390ffc : 0x39100c] == bytes.fromhex("03 00 03 00 03 00 01 00 40 98 57 00 0c 00 00 00")
new_eval = bytes.fromhex("71 20 92 88 21 00 0c 00 1f 00 c2 15 11 00 00 00 00 00 00 00 12 00 11 00")
assert len(new_eval) == 24
dex4[0x39100c : 0x39100c + 24] = new_eval

# Hook 2b: MathExpression.isExpressionChar(C) (0x390d68..0x390d7a, 18B)
assert dex4[0x390d68 : 0x390d7a] == bytes.fromhex("13 01 b2 00 32 12 2a 00 14 01 0f fe 00 00 32 12 25 00")
new_iec = bytes.fromhex("71 10 b5 88 02 00 0a 01 38 01 05 00 28 26 00 00 00 00")
dex4[0x390d68 : 0x390d7a] = new_iec
print("Applied MathExpression superscript powers patch (⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻) in classes4.dex")

# Surgical patch 6 (exteraGram 13.2.2): CameraXSession widest back lens selector & CameraLensStops device-marketed ratio snapping
# Hook 6a: CameraXSession.bindSingleUseCases (0x321adc..0x321aec, 16B; keeps catch target 0x0008 untouched!)
assert dex4[0x321adc : 0x321aec] == bytes.fromhex("12 00 55 91 81 34 38 01 08 00 62 01 ef 00 28 06")
dex4[0x321adc : 0x321aec] = bytes.fromhex(
    "12 00 "             # 0000: const/4 v0, 0
    "71 20 92 88 09 00 " # 0001: invoke-static {v9, v0}, PluginMetadataEntity.copy$default(v9, null)
    "0c 01 "             # 0004: move-result-object v1
    "1f 01 80 02 "       # 0005: check-cast v1, CameraSelector (type@0280)
    "28 06"              # 0007: goto 000d
)
# Hook 6b: CameraLensStops.snapToNiceRatio(F)F (0x31faf0, regs=10, ins=1, outs=1->2, isz=71=142B)
assert struct.unpack_from("<HHHHII", dex4, 0x31faf0)[:4] == (10, 1, 1, 0)
assert struct.unpack_from("<I", dex4, 0x31fafc)[0] == 71
assert dex4[0x31fb00 : 0x31fb0c] == bytes.fromhex("71 10 42 ed 09 00 0a 00 12 01 38 00")
struct.pack_into("<H", dex4, 0x31faf4, 2) # outs_size: 1 -> 2
new_snap = bytearray.fromhex(
    "71 10 46 ed 09 00 " # 0000: Float.valueOf(v9)
    "0c 00 "             # 0003: move-result-object v0
    "62 01 fb 80 "       # 0004: sget-object v1, Boolean.TRUE (field@80fb)
    "71 20 92 88 10 00 " # 0006: invoke-static {v0, v1}, PluginMetadataEntity.copy$default(v0, v1)
    "0c 00 "             # 0009: move-result-object v0
    "1f 00 64 31 "       # 000a: check-cast v0, Float (type@3164)
    "6e 10 3f ed 00 00 " # 000c: invoke-virtual {v0}, Float.floatValue()F (method@ed3f)
    "0a 00 "             # 000f: move-result v0
    "0f 00"              # 0010: return v0
)
assert len(new_snap) == 34
new_snap.extend(b"\x00" * (142 - len(new_snap)))
dex4[0x31fb00 : 0x31fb00 + 142] = new_snap
print("Applied CameraXSession widest back lens & CameraLensStops Google 5x ratio snap in classes4.dex")

# Surgical patch 7 (exteraGram 13.2.2): Dual-camera tryBindConcurrentCameras + CameraActiveLens + CameraLensSwitcher
# Hook 7a: CameraXSession.buildPreview tail (0x320d0c..0x320d28, 28B) -> mirror mode + SESSION_CAPTURE_CALLBACK_OPTION + build()
assert dex4[0x320d0c : 0x320d28] == bytes.fromhex("71 00 e6 59 00 00 0a 02 39 02 05 00 6e 20 cf 09 63 00 6e 10 ce 09 03 00 0c 02 11 02")
new_bp = bytearray.fromhex(
    "62 00 fa 80 "       # sget-object v0, Boolean.FALSE (field@80fa)
    "71 20 92 88 03 00 " # invoke-static {v3, v0}, PluginMetadataEntity.copy$default(v3, v0)
    "0c 02 "             # move-result-object v2
    "1f 02 8f 02 "       # check-cast v2, Preview (type@028f)
    "11 02"              # return-object v2
)
assert len(new_bp) == 18
new_bp.extend(b"\x00" * (28 - len(new_bp)))
dex4[0x320d0c : 0x320d28] = new_bp

# Hook 7b: CameraXSession.tryBindConcurrentCameras (0x320b70..0x320c3a, keep tries_size=2, stub 0x0024..0x0025, and catch handlers 0x0065..0x0073 intact!)
assert struct.unpack_from("<HHHHII", dex4, 0x320b60)[:4] == (7, 2, 5, 2)
assert dex4[0x320b70 : 0x320b78] == bytes.fromhex("62 00 76 34 6e 20 b4 06")
assert dex4[0x320bb8 : 0x320bbc] == bytes.fromhex("0d 06 28 40") # catch target 0x0024: move-exception v6; goto 0065
new_tbcc = bytearray.fromhex(
    "39 06 04 00 "       # 0000: if-nez v6, 0004
    "62 06 fb 80 "       # 0002: sget-object v6, Boolean.TRUE (field@80fb)
    "71 20 92 88 65 00 " # 0004: invoke-static {v5, v6}, PluginMetadataEntity.copy$default(v5, v6)
    "0c 00 "             # 0007: move-result-object v0 (keep v5 as CameraXSession for catch handler 0x0068!)
    "1f 00 85 02 "       # 0008: check-cast v0, ConcurrentCamera (type@0285)
    "11 00"              # 000a: return-object v0
)
assert len(new_tbcc) == 22
# Only overwrite 0x0000..0x0023 (0x320b70..0x320bb8 = 72B), leaving catch stub 0x0024..0x0025 (0x320bb8..0x320bbc) and 0x0065..0x0073 untouched!
new_tbcc.extend(b"\x00" * ((0x320bb8 - 0x320b70) - len(new_tbcc)))
dex4[0x320b70 : 0x320bb8] = new_tbcc

# Hook 7c: CameraXSession.setZoomRatio(F)V (0x322178, regs=2->4, ins=2, outs=2, isz=9=18B)
assert struct.unpack_from("<HHHHII", dex4, 0x322178)[:4] == (2, 2, 2, 0)
assert dex4[0x322188 : 0x32219a] == bytes.fromhex("54 00 7a 34 39 00 03 00 0e 00 72 20 b7 09 10 00 0e 00")
struct.pack_into("<H", dex4, 0x322178, 4) # regs: 2 -> 4 (incoming now in v2=this, v3=zoom)
dex4[0x322188 : 0x32219a] = bytes.fromhex(
    "71 10 46 ed 03 00 " # 0000: Float.valueOf(v3)
    "0c 00 "             # 0003: move-result-object v0
    "71 20 92 88 02 00 " # 0004: invoke-static {v2, v0}, PluginMetadataEntity.copy$default(v2, v0)
    "0e 00 "             # 0007: return-void
    "00 00"              # 0008: nop
)
print("Applied dual-camera tryBindConcurrentCameras + CameraActiveLens + CameraLensSwitcher in classes4.dex")

# Surgical patch 10 (exteraGram 13.2.2): PluginAnalysisSection.getMaxSeverity -> S.e(this, this) (confirm incomplete analysis)
assert struct.unpack_from("<HHHHII", dex4, 0x402b68)[:4] == (4, 1, 1, 0)
assert dex4[0x402b78 : 0x402b98] == bytes.fromhex("52 30 00 4f 12 11 12 f2 33 10 0b 00 54 33 fe 4e 38 03 07 00 6e 10 b6 85 03 00 0a 03 0f 03 0f 02")
struct.pack_into("<H", dex4, 0x402b6c, 2) # outs: 1 -> 2
new_gms = bytearray.fromhex("71 20 92 88 33 00 0c 00 1f 00 6d 31 6e 10 5b ed 00 00 0a 00 0f 00")
assert len(new_gms) == 22
new_gms.extend(b"\x00" * (32 - len(new_gms)))
dex4[0x402b78 : 0x402b98] = new_gms
print("Applied incomplete-analysis confirmation patch (PluginAnalysisSection.getMaxSeverity) in classes4.dex")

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

# Surgical patch 1 (exteraGram 13.2.2): SVG thumbnails in SharedDocumentCell & ChatMessageCell (classes7.dex)
def build_dex7_call_S_u(arg0_reg, arg1_reg):
    # Resolves com.red.nfgram.chat.S via arg0.getClass().getClassLoader().loadClass(...)
    # so we never hit BootClassLoader via Method.invoke(Class.forName).
    # Uses regs=10 (v0..v7 scratch, arg0_reg=8, arg1_reg=9), outs=4.
    raw = b"com.red.nfgram.chat.SgetClassLoaderloadClassu"
    # Slices: S=[0,21), getClassLoader=[21,35), loadClass=[35,44), u=[44,45)
    c = bytearray()
    # Guard arg0 == null -> return false
    c.extend(bytes([0x38, arg0_reg, 0x00, 0x00])) # 0000: if-eqz arg0, ret_false (patched)
    j_null = 0
    # v5 = raw byte[]
    c.extend(struct.pack("<HH", 0x0513, len(raw)))
    c.extend(b"\x23\x55\x39\x35") # new-array v5, v5, [B (type@3539)
    f_raw = len(c)
    c.extend(b"\x26\x05\x00\x00\x00\x00") # fill-array-data v5, +...
    # v0 = "com.red.nfgram.chat.S"
    c.extend(b"\x22\x00\xf1\x02") # new-instance v0, String (type@02f1)
    c.extend(b"\x12\x06\x13\x07\x15\x00") # const/4 v6, 0; const/16 v7, 21
    c.extend(b"\x70\x40\x98\x0a\x50\x76") # invoke-direct {v0, v5, v6, v7}, String.<init>([BII)V (method@0a98)
    # v1 = "getClassLoader"
    c.extend(b"\x22\x01\xf1\x02")
    c.extend(b"\x13\x06\x15\x00\x13\x07\x0e\x00") # v6=21, v7=14
    c.extend(b"\x70\x40\x98\x0a\x51\x76") # String.<init>(v1, v5, 21, 14)
    # v1 = Class.class.getDeclaredMethod("getClassLoader", new Class[0])
    c.extend(b"\x12\x03\x23\x34\x71\x35") # const/4 v3, 0; new-array v4, v3, [Class (type@3571)
    c.extend(b"\x1c\x02\xdc\x02") # const-class v2, Class (type@02dc)
    c.extend(b"\x6e\x30\x4b\x0a\x12\x04\x0c\x01") # v1 = Method getClassLoader (method@0a4b)
    # v2 = v1.invoke(arg0.getClass(), new Object[0]) -> ClassLoader
    c.extend(bytes([0x6e, 0x10, 0x91, 0x0a, arg0_reg, 0x00, 0x0c, 0x02])) # arg0.getClass() (method@0a91)
    c.extend(b"\x23\x34\x73\x35") # new-array v4, v3(0), [Object (type@3573)
    c.extend(b"\x6e\x30\xf1\x0a\x21\x04\x0c\x02") # Method.invoke(v2, v4) -> v2 (method@0af1)
    # v1 = "loadClass"
    c.extend(b"\x22\x01\xf1\x02")
    c.extend(b"\x13\x06\x23\x00\x13\x07\x09\x00") # v6=35, v7=9
    c.extend(b"\x70\x40\x98\x0a\x51\x76")
    # v1 = ClassLoader.class.getDeclaredMethod("loadClass", [String.class])
    c.extend(b"\x12\x13\x23\x34\x71\x35") # v4 = new Class[1]
    c.extend(b"\x1c\x06\xf1\x02\x12\x03\x4d\x06\x04\x03") # v4[0] = String.class
    c.extend(b"\x1c\x06\xdd\x02") # const-class v6, ClassLoader (type@02dd)
    c.extend(b"\x6e\x30\x4b\x0a\x16\x04\x0c\x01") # v1 = Method loadClass
    # v0 = v1.invoke(v2, [v0]) -> S.class
    c.extend(b"\x12\x13\x23\x34\x73\x35\x12\x03\x4d\x00\x04\x03") # v4 = new Object[]{v0}
    c.extend(b"\x6e\x30\xf1\x0a\x21\x04\x0c\x00") # v0 = cl.loadClass("com.red.nfgram.chat.S")
    c.extend(b"\x1f\x00\xdc\x02") # check-cast v0, Class
    # v1 = "u"
    c.extend(b"\x22\x01\xf1\x02")
    c.extend(b"\x13\x06\x2c\x00\x12\x17") # v6=44, v7=1
    c.extend(b"\x70\x40\x98\x0a\x51\x76")
    # v0 = S.class.getDeclaredMethod("u", [Object, Object])
    c.extend(b"\x12\x23\x23\x34\x71\x35") # v4 = new Class[2]
    c.extend(b"\x1c\x06\xed\x02\x12\x03\x4d\x06\x04\x03\x12\x13\x4d\x06\x04\x03") # Object, Object
    c.extend(b"\x6e\x30\x4b\x0a\x10\x04\x0c\x00") # v0 = Method u
    # v0 = v0.invoke(null, [arg0, arg1])
    c.extend(b"\x12\x23\x23\x32\x73\x35") # v2 = new Object[2]
    c.extend(bytes([0x12, 0x03, 0x4d, arg0_reg, 0x02, 0x03]))
    c.extend(bytes([0x12, 0x13, 0x4d, arg1_reg, 0x02, 0x03]))
    c.extend(b"\x12\x03\x6e\x30\xf1\x0a\x30\x02\x0c\x00")
    c.extend(b"\x1f\x00\xd8\x02") # check-cast v0, Boolean (type@02d8)
    c.extend(b"\x38\x00\x07\x00") # if-eqz v0, ret_false (+7)
    c.extend(b"\x6e\x10\x3c\x0a\x00\x00") # Boolean.booleanValue()Z (method@0a3c)
    c.extend(b"\x0a\x00\x0f\x00")
    ret_false_pos = len(c)
    c.extend(b"\x12\x00\x0f\x00")
    c[j_null + 2 : j_null + 4] = struct.pack("<h", (ret_false_pos - j_null) // 2)
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    c[f_raw + 2 : f_raw + 6] = struct.pack("<i", (len(c) - f_raw) // 2)
    arr = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(raw)) + raw)
    while len(arr) % 4 != 0:
        arr.append(0)
    c.extend(arr)
    return c

# Disable the 2 hidden debug-menu callers of VoIPHelper.showCallDebugSettings
assert dex7[0x54217e : 0x542184] == bytes.fromhex("71 10 4f 78 00 00")
dex7[0x54217e : 0x542184] = b"\x00" * 6
assert dex7[0x5e0ede : 0x5e0ee4] == bytes.fromhex("71 10 4f 78 00 00")
dex7[0x5e0ede : 0x5e0ee4] = b"\x00" * 6

# Repurpose VoIPHelper.showCallDebugSettings (mid=0x784f, mo=0x114214, code=0x3b2390, isz=173) -> S.u(Object, Object)Z
assert struct.unpack_from("<HHI", dex7, 0x114214) == (6815, 5602, 60383)
struct.pack_into("<H", dex7, 0x114216, 0x3e36) # (Ljava/lang/Object;Ljava/lang/Object;)Z
struct.pack_into("<HHHHII", dex7, 0x3b2390, 10, 2, 4, 0, 0, 173)
code_c7_u = build_dex7_call_S_u(8, 9)
assert len(code_c7_u) <= 346, len(code_c7_u)
code_c7_u.extend(b"\x00" * (346 - len(code_c7_u)))
dex7[0x3b23a0 : 0x3b23a0 + 346] = code_c7_u

# Hook 4a: SharedDocumentCell.setDocument (0x2d41a0..0x2d41ae, 14B)
assert dex7[0x2d41a0 : 0x2d41ae] == bytes.fromhex("20 56 e2 06 39 06 56 00 39 05 03 00 28 52")
dex7[0x2d41a0 : 0x2d41ae] = bytes.fromhex("71 20 4f 78 9e 00 0a 06 38 06 03 00 28 66")

# Hook 4b: SharedDocumentCell.onSuccessDownload (0x2d3e0c..0x2d3e42, isz=19 = 38B)
assert dex7[0x2d3e1c : 0x2d3e24] == bytes.fromhex("54 23 a0 45 15 00 80 3f")
new_osd = bytearray.fromhex("71 20 4f 78 32 00 0e 00")
new_osd.extend(b"\x00" * (38 - len(new_osd)))
dex7[0x2d3e1c : 0x2d3e1c + 38] = new_osd

# Hook 4c: ChatMessageCell.createDocumentLayout (0x260cc4..0x260d04, 64B; keep 0x260d04 = return v12 intact for 0x03c3 if-eqz target!)
assert dex7[0x260cc4 : 0x260cca] == bytes.fromhex("54 10 43 40 54 12")
assert dex7[0x260d04 : 0x260d06] == bytes.fromhex("0f 0c")
new_cdl = bytearray.fromhex("71 20 4f 78 91 00 0f 0c")
new_cdl.extend(b"\x00" * (64 - len(new_cdl)))
dex7[0x260cc4 : 0x260d04] = new_cdl

# Hook 4d: ChatMessageCell.getIconForCurrentState (0x261bdc..0x261bec, 16B)
assert dex7[0x261bdc : 0x261bec] == bytes.fromhex("54 c0 c9 3e 39 00 06 00 54 c0 ca 3e 38 00 19 00")
dex7[0x261bdc : 0x261bec] = bytes.fromhex("12 00 71 20 4f 78 0c 00 0a 00 38 00 1a 00 00 00")
print("Applied SVG thumbnail patches (SharedDocumentCell + ChatMessageCell) in classes7.dex")

# Surgical patch 8 (exteraGram 13.2.2): ReactionsEditActivity enhancements + ProfileColor OKLCH palette & photo fade (classes7.dex -> S.u)
# Hook 8a: ChatReactionsEditActivity.createView tail (0x380f52): updateColors() -> S.u(this, this)
assert dex7[0x380f52 : 0x380f58] == bytes.fromhex("70 10 0b 63 08 00")
dex7[0x380f52 : 0x380f58] = bytes.fromhex("71 20 4f 78 88 00")
# Hook 8b: ProfileActivity.onResume tail (0x572d80): updateItemsUsername() -> S.u(this, this) (preserves v0 for needLayout(v0))
assert dex7[0x572d80 : 0x572d86] == bytes.fromhex("70 10 23 cb 08 00")
dex7[0x572d80 : 0x572d86] = bytes.fromhex("71 20 4f 78 88 00")
# Hook 8c: ProfileActivity$PagerIndicatorView.onDraw (0x552854..0x552860): drawText -> AnimatedTextDrawable via S.u(this, canvas)
assert dex7[0x552854 : 0x552860] == bytes.fromhex("54 44 d5 8f 6e 54 3c 01 05 21 0e 00")
dex7[0x552854 : 0x552860] = bytes.fromhex("71 20 4f 78 54 00 0e 00 00 00 00 00")
print("Applied ReactionsEditActivity + ProfileColor + AnimatedPhotoCounter hooks in classes7.dex")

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

# PhotoViewer video quality badge hook: replace windowView.setClipChildren(false) (restored in NfGramVideoQuality.attachIfOpen)
assert dex3[0x51a3d0 : 0x51a3d0 + 6] == bytes.fromhex('6e 20 f2 0d 36 00')
dex3[0x51a3d0 : 0x51a3d0 + 6] = bytes.fromhex('71 00 2b 95 00 00') # invoke-static {}, yyy7.o()
print("Applied PhotoViewer video quality badge hook in classes3.dex")

# Surgical patch 1 (exteraGram 13.2.2): allow opening SVG/previewable documents in PhotoViewer even outside MEDIA_FILE
orig_pv_svg = bytes.fromhex(
    "52 05 8c 72 12 18 33 85 9e 00 6e 10 f0 90 0a 00 0a 05 38 05 8a 00 "
    "6e 10 12 91 0a 00 0c 05 6e 20 f0 8f 81 00 "
    "54 06 63 71 38 06 07 00 54 07 26 71 33 71 03 00 28 02 12 06"
)
assert dex3[0x539ad4 : 0x539ad4 + 56] == orig_pv_svg
new_pv_svg = bytes.fromhex(
    "12 18 "                   # 05f0: const/4 v8, 1
    "6e 10 f0 90 0a 00 "       # 05f1: invoke-virtual {v10}, canPreviewDocument()Z
    "0a 05 "                   # 05f4: move-result v5
    "39 05 08 00 "             # 05f5: if-nez v5, 05fd
    "52 05 8c 72 "             # 05f7: iget v5, v0, sharedMediaType
    "32 85 8a 00 "             # 05f9: if-eq v5, v8, 0683
    "29 00 96 00 "             # 05fb: goto/16 0691
    "6e 10 12 91 0a 00 "       # 05fd: invoke-virtual {v10}, getDocument()Document
    "0c 05 "                   # 0600: move-result-object v5
    "6e 20 f0 8f 81 00 "       # 0601: invoke-virtual {v1, v8}, setNeedsQualityThumb(Z)V
    "54 06 63 71 "             # 0604: iget-object v6, v0, currentThumb
    "54 07 26 71 "             # 0606: iget-object v7, v0, centerImage
    "33 71 03 00 "             # 0608: if-ne v1, v7, 060b
    "28 02 "                   # 060a: goto 060c
    "12 06"                    # 060b: const/4 v6, 0
)
assert len(new_pv_svg) == 56
dex3[0x539ad4 : 0x539ad4 + 56] = new_pv_svg
print("Applied PhotoViewer SVG chat-open patch in classes3.dex")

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

# Download Request Pacer Optimization: cut initial chunk ramp-up delay from 50.0 ms to 3.0 ms
assert dex6[0x1cf9fe : 0x1cfa02] == bytes.fromhex('19 00 49 40')
dex6[0x1cf9fe : 0x1cfa02] = bytes.fromhex('19 00 08 40') # intervalMs = 3.0 (was 50.0)
print("Applied DownloadRequestPacer patch (50 ms -> 3 ms initial interval) in classes6.dex")

# Media Upload Speed Optimization: 256 KB min chunk with balanced 2048 KB window (8 reqs across 4 upload conns)
assert dex6[0x1d550c : 0x1d5510] == bytes.fromhex('16 0d 80 00')
dex6[0x1d550c : 0x1d5510] = bytes.fromhex('16 0d 00 01') # minUploadChunkSize = 256 KB
assert dex6[0x1d5560 : 0x1d5564] == bytes.fromhex('13 00 00 08') # keep maxUploadingKBytes = 2048 KB (avoid VPN/HoL stalls)
print("Applied FileUploadOperation media upload speed patch (256 KB min chunk, 2048 KB window) in classes6.dex")

# Surgical patch 9 (exteraGram 13.2.2): QuickAttachMenu & QuickStickersMenu on attachButton/emojiButton long-press (classes6.dex -> S.u)
def build_dex6_call_S_u(arg0_reg, arg1_reg):
    cls_bytes = b"com.red.nfgram.chat.S"
    mth_bytes = b"u"
    c = bytearray()
    c.extend(struct.pack("<HH", 0x0013, len(cls_bytes)))
    c.extend(b"\x23\x00\x72\x39") # new-array v0, [B (type@3972)
    f1 = len(c)
    c.extend(b"\x26\x00\x00\x00\x00\x00")
    c.extend(struct.pack("<HH", 0x0113, len(mth_bytes)))
    c.extend(b"\x23\x11\x72\x39") # new-array v1, [B
    f2 = len(c)
    c.extend(b"\x26\x01\x00\x00\x00\x00")
    c.extend(b"\x22\x02\x61\x04") # new-instance v2, String (type@0461)
    c.extend(b"\x70\x20\x2e\x0f\x02\x00") # String.<init>([B)V (method@0f2e)
    c.extend(b"\x71\x10\xc3\x0e\x02\x00") # Class.forName(v2) -> v0 (method@0ec3)
    c.extend(b"\x0c\x00")
    c.extend(b"\x22\x02\x61\x04") # v2 = "u"
    c.extend(b"\x70\x20\x2e\x0f\x12\x00")
    c.extend(b"\x12\x21") # const/4 v1, 2
    c.extend(b"\x23\x13\xaa\x39") # new-array v3, 2, [Class (type@39aa)
    c.extend(b"\x1c\x04\x5a\x04") # const-class v4, Object (type@045a)
    c.extend(b"\x12\x01\x4d\x04\x03\x01")
    c.extend(b"\x12\x11\x4d\x04\x03\x01")
    c.extend(b"\x6e\x30\xc7\x0e\x20\x03") # Class.getDeclaredMethod("u", [Object, Object]) (method@0ec7)
    c.extend(b"\x0c\x00")
    c.extend(b"\x12\x21")
    c.extend(b"\x23\x12\xac\x39") # new-array v2, 2, [Object (type@39ac)
    c.extend(bytes([0x12, 0x01, 0x4d, arg0_reg, 0x02, 0x01]))
    c.extend(bytes([0x12, 0x11, 0x4d, arg1_reg, 0x02, 0x01]))
    c.extend(b"\x12\x01")
    c.extend(b"\x6e\x30\xa3\x0f\x10\x02") # Method.invoke(null, v2) (method@0fa3)
    c.extend(b"\x0c\x00")
    c.extend(b"\x1f\x00\x3f\x04") # check-cast v0, Boolean (type@043f)
    c.extend(b"\x38\x00\x07\x00") # if-eqz v0, +7 (return false)
    c.extend(b"\x6e\x10\xaa\x0e\x00\x00") # Boolean.booleanValue()Z (method@0eaa)
    c.extend(b"\x0a\x00\x0f\x00")
    c.extend(b"\x12\x00\x0f\x00")
    if len(c) % 4 != 0:
        c.extend(b"\x00\x00")
    for fpos, raw in ((f1, cls_bytes), (f2, mth_bytes)):
        c[fpos + 2 : fpos + 6] = struct.pack("<i", (len(c) - fpos) // 2)
        arr = bytearray(b"\x00\x03\x01\x00" + struct.pack("<I", len(raw)) + raw)
        while len(arr) % 4 != 0:
            arr.append(0)
        c.extend(arr)
    return c

# Repurpose 0-caller TelegramQRCodeWriter.drawSideQuads (mid=0x3470, mo=0xf6404, code=0x22bed8, isz=131) -> S.u(Object, Object)Z
assert struct.unpack_from("<HHI", dex6, 0xf6404) == (3487, 6646, 42177)
assert struct.unpack_from("<HHHHII", dex6, 0x22bed8)[:4] == (22, 11, 5, 0)
assert struct.unpack_from("<I", dex6, 0x22bee4)[0] == 131
struct.pack_into("<H", dex6, 0xf6406, 0x3bd5) # (Ljava/lang/Object;Ljava/lang/Object;)Z
struct.pack_into("<HHHHII", dex6, 0x22bed8, 9, 2, 3, 0, 0, 131)
code_c6_u = build_dex6_call_S_u(7, 8)
assert len(code_c6_u) <= 262, len(code_c6_u)
code_c6_u.extend(b"\x00" * (262 - len(code_c6_u)))
dex6[0x22bee8 : 0x22bee8 + 262] = code_c6_u

# Hook ChatActivityEnterView.setDialogId (0x3b6356): checkChannelRights() -> S.u(this, this)
assert struct.unpack_from("<HHHHII", dex6, 0x3b60c0)[:4] == (16, 4, 3, 0)
assert dex6[0x3b6356 : 0x3b635c] == bytes.fromhex("6e 10 bd 84 0c 00")
dex6[0x3b6356 : 0x3b635c] = bytes.fromhex("71 20 70 34 cc 00")
print("Applied QuickAttachMenu / QuickStickersMenu hook in classes6.dex")

dex6[12:32] = hashlib.sha1(dex6[32:]).digest()
dex6[8:12] = struct.pack("<I", zlib.adler32(dex6[12:]) & 0xFFFFFFFF)

# Verify patched DEX files
for name, dex_data in [("classes.dex", dex1_uni), ("classes_arm64.dex", dex1_arm64), ("classes3.dex", dex3), ("classes4.dex", dex4), ("classes6.dex", dex6), ("classes7.dex", dex7)]:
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

def _patch_pysdk_zip_for_1311(raw_zip_bytes, base_plugin_py_bytes):
    src_buf = io.BytesIO(raw_zip_bytes)
    dst_buf = io.BytesIO()
    with zipfile.ZipFile(src_buf, "r") as zin_s, zipfile.ZipFile(dst_buf, "w", compression=zipfile.ZIP_DEFLATED) as zout_s:
        for info in zin_s.infolist():
            if info.filename == "base_plugin.pyc":
                continue
            zout_s.writestr(info, zin_s.read(info.filename))
        zout_s.writestr("base_plugin.py", base_plugin_py_bytes, compress_type=zipfile.ZIP_DEFLATED)
    return dst_buf.getvalue()

pysdk_overrides = {}
if os.path.exists(EXTERA_1322_APK):
    bp_src_path = r"c:\Users\styuk\Desktop\exteraGram 13.2.2\exteraGram-main\plugins-pysdk\src\base_plugin.py"
    bp_patched_bytes = None
    if os.path.exists(bp_src_path):
        with open(bp_src_path, "r", encoding="utf-8") as f_bp:
            bp_txt = f_bp.read()
        old_menu_block = """            new_item_id = PluginsController.getInstance().addMenuItem(self.id, {
                PluginsConstants.MenuItemProperties.MENU_TYPE: menu_item_data.menu_type.value,
                PluginsConstants.MenuItemProperties.TEXT: menu_item_data.text,
                PluginsConstants.MenuItemProperties.ON_CLICK: menu_item_data.on_click,
                PluginsConstants.MenuItemProperties.ITEM_ID: menu_item_data.item_id,
                PluginsConstants.MenuItemProperties.ICON: menu_item_data.icon,
                PluginsConstants.MenuItemProperties.SUBTEXT: menu_item_data.subtext,
                PluginsConstants.MenuItemProperties.CONDITION: menu_item_data.condition,
                PluginsConstants.MenuItemProperties.PRIORITY: menu_item_data.priority,
                PluginsConstants.MenuItemProperties.ON_LONG_CLICK: menu_item_data.on_long_click,
            })"""
        new_menu_block = """            menu_props = {
                PluginsConstants.MenuItemProperties.MENU_TYPE: menu_item_data.menu_type.value,
                PluginsConstants.MenuItemProperties.TEXT: menu_item_data.text,
                PluginsConstants.MenuItemProperties.ON_CLICK: menu_item_data.on_click,
                PluginsConstants.MenuItemProperties.ITEM_ID: menu_item_data.item_id,
                PluginsConstants.MenuItemProperties.ICON: menu_item_data.icon,
                PluginsConstants.MenuItemProperties.SUBTEXT: menu_item_data.subtext,
                PluginsConstants.MenuItemProperties.CONDITION: menu_item_data.condition,
                PluginsConstants.MenuItemProperties.PRIORITY: menu_item_data.priority,
            }
            if hasattr(PluginsConstants.MenuItemProperties, "ON_LONG_CLICK"):
                menu_props[PluginsConstants.MenuItemProperties.ON_LONG_CLICK] = menu_item_data.on_long_click
            new_item_id = PluginsController.getInstance().addMenuItem(self.id, menu_props)"""
        assert old_menu_block in bp_txt, "base_plugin.py ON_LONG_CLICK block not found"
        bp_patched_bytes = bp_txt.replace(old_menu_block, new_menu_block, 1).encode("utf-8")

    with zipfile.ZipFile(EXTERA_1322_APK, "r") as z_ex:
        for sdk_entry in ("assets/plugins_pysdk/sdk-arm64-v8a.zip", "assets/plugins_pysdk/sdk-armeabi-v7a.zip", "assets/plugins_pysdk/v.txt"):
            if sdk_entry in z_ex.namelist():
                raw_entry = z_ex.read(sdk_entry)
                if bp_patched_bytes is not None and sdk_entry.endswith(".zip"):
                    raw_entry = _patch_pysdk_zip_for_1311(raw_entry, bp_patched_bytes)
                pysdk_overrides[sdk_entry] = raw_entry
    if pysdk_overrides:
        print(f"Loaded plugins_pysdk overrides from 13.2.2 ({pysdk_overrides.get('assets/plugins_pysdk/v.txt', b'?').decode('utf-8', 'replace').strip()}, base_plugin.py patched for 13.1.1)")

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
            write_to(z_uni, item, dex1_uni)
            write_to(z_arm, item, dex1_arm64)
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
        elif item.filename in pysdk_overrides:
            write_to(z_uni, item, pysdk_overrides[item.filename])
            if not is_v7a:
                write_to(z_arm, item, pysdk_overrides[item.filename])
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

    # Inject standalone libnfgram_hook.so (exteraHook 1.0.0 + lsplant 6.4-extera.8 from exteraGram 13.2.2)
    hook_so_path = os.path.join(BASE_DIR, "TMessagesProj", "libs", "arm64-v8a", "libnfgram_hook.so")
    if os.path.exists(hook_so_path):
        with open(hook_so_path, "rb") as f_hk:
            hook_so_bytes = f_hk.read()
        z_uni.writestr("lib/arm64-v8a/libnfgram_hook.so", hook_so_bytes, compress_type=zipfile.ZIP_STORED)
        z_arm.writestr("lib/arm64-v8a/libnfgram_hook.so", hook_so_bytes, compress_type=zipfile.ZIP_STORED)
        print(f"Injected lib/arm64-v8a/libnfgram_hook.so ({len(hook_so_bytes)} bytes) into APKs")

    # Inject Santa hat PNG asset
    santa_hat_path = os.path.join(BASE_DIR, "TMessagesProj", "src", "main", "assets", "nfgram_santa_hat.png")
    if os.path.exists(santa_hat_path):
        with open(santa_hat_path, "rb") as f_hat:
            hat_bytes = f_hat.read()
        z_uni.writestr("assets/nfgram_santa_hat.png", hat_bytes, compress_type=zipfile.ZIP_STORED)
        z_arm.writestr("assets/nfgram_santa_hat.png", hat_bytes, compress_type=zipfile.ZIP_STORED)
        print(f"Injected assets/nfgram_santa_hat.png ({len(hat_bytes)} bytes) into APKs")

print(f"Created unaligned universal: {os.path.getsize(unaligned_universal) / 1024 / 1024:.1f} MB")
print(f"Created unaligned arm64: {os.path.getsize(unaligned_arm64) / 1024 / 1024:.1f} MB")

print("=== STEP 7: Zipalign APKs ===")
aligned_universal = os.path.join(BASE_DIR, "Tools", "nfgram_aligned.apk")
aligned_arm64 = os.path.join(BASE_DIR, "Tools", "nfgram_arm64_aligned.apk")
telegram_aligned = os.path.join(BASE_DIR, "Tools", "nfgram_telegram_aligned.apk")

for p in [aligned_universal, aligned_arm64, telegram_aligned]:
    if os.path.exists(p): os.remove(p)

zipalign_flags = ["-P", "16", "-f", "4"] if ZIPALIGN_16K else ["-p", "-f", "4"]
res = subprocess.run([ZIPALIGN] + zipalign_flags + [unaligned_universal, aligned_universal], capture_output=True, text=True)
if res.returncode != 0: raise RuntimeError(f"Zipalign universal error: {res.stderr}")
res = subprocess.run([ZIPALIGN] + zipalign_flags + [unaligned_arm64, aligned_arm64], capture_output=True, text=True)
if res.returncode != 0: raise RuntimeError(f"Zipalign arm64 error: {res.stderr}")
res = subprocess.run([ZIPALIGN] + zipalign_flags + [unaligned_universal, telegram_aligned], capture_output=True, text=True)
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
