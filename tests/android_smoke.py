"""Booted Android emulator checks. Physical device, mobile network, Bluetooth and calls are out of scope."""
import math
import re
import struct
import tempfile
import wave
import subprocess
import sys
import time
import xml.etree.ElementTree as xml
from pathlib import Path

PKG = "org.lishi.music"
EVIDENCE = Path("emulator-evidence")


def adb(*args, timeout=90):
    return subprocess.run(["adb", *args], capture_output=True, check=True, timeout=timeout).stdout


def dump(name):
    adb("shell", "rm", "-f", "/sdcard/global-music-audit.xml", timeout=12)
    result = adb("shell", "uiautomator", "dump", "/sdcard/global-music-audit.xml", timeout=35)
    if b"ERROR" in result:
        raise AssertionError(result.decode(errors="replace"))
    contents = adb("shell", "cat", "/sdcard/global-music-audit.xml")
    (EVIDENCE / (name + ".xml")).write_bytes(contents)
    return list(xml.fromstring(contents).iter("node"))


def assert_ui(name, *choices):
    last_error = ""
    system_dialog_count = 0
    for _ in range(7):
        try:
            nodes = dump(name)
            if any(node.get("package") == "android" and node.get("text") == "System UI isn't responding" for node in nodes):
                buttons = {node.get("resource-id"): node for node in nodes}
                system_dialog_count += 1
                choice = "android:id/aerr_wait" if system_dialog_count == 1 else "android:id/aerr_close"
                if choice in buttons:
                    record(f"System UI ANR obstructed {name}. Acknowledged emulator dialog ({choice}).")
                    tap(buttons[choice])
                    time.sleep(5)
                    continue
            for node in nodes:
                if node.get("package") == PKG and node.get("text") in choices:
                    return node
        except (subprocess.TimeoutExpired, subprocess.CalledProcessError, xml.ParseError, AssertionError) as error:
            last_error = f" Last UI dump error: {error}"
        time.sleep(2)
    raise AssertionError(f"{name} is missing {choices}.{last_error}")


def tap(node):
    x, y, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    adb("shell", "input", "tap", str((x + right) // 2), str((y + bottom) // 2))


def start():
    result = adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity", timeout=45).decode()
    if "Error" in result or "Starting:" not in result:
        raise AssertionError(result)
    record(result.strip())


def record(message):
    print(message, flush=True)
    with (EVIDENCE / "results.txt").open("a") as file:
        file.write(message + "\n")


def create_music_fixture():
    with tempfile.TemporaryDirectory() as directory:
        song = Path(directory) / "GlobalAuditTone.wav"
        with wave.open(str(song), "wb") as stream:
            stream.setparams((1, 2, 8000, 0, "NONE", "not compressed"))
            one_second = b"".join(struct.pack("<h", int(900 * math.sin(2 * math.pi * 440 * i / 8000))) for i in range(8000))
            stream.writeframes(one_second * 90)
        adb("shell", "mkdir", "-p", "/sdcard/Music")
        adb("push", str(song), "/sdcard/Music/")
    adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
        "-d", "file:///sdcard/Music/GlobalAuditTone.wav")
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk").strip())
    permission = "READ_MEDIA_AUDIO" if sdk >= 33 else "READ_EXTERNAL_STORAGE"
    adb("shell", "pm", "grant", PKG, f"android.permission.{permission}")


def controls(name, state):
    for _ in range(12):
        data = adb("shell", "dumpsys", "media_session").decode()
        (EVIDENCE / f"{name}.txt").write_text(data)
        session = re.search(r"package=org\.lishi\.music[^\n]*([\s\S]{0,2200}?)state=PlaybackState \{state=(\d+)", data)
        if session and int(session[2]) == state:
            return
        time.sleep(1)
    raise AssertionError(f"Expected media session state {state}: {name}")


def capture_player():
    for mode, setting in (("light", "no"), ("dark", "yes")):
        adb("shell", "cmd", "uimode", "night", setting)
        adb("shell", "am", "force-stop", PKG)
        start()
        tap(assert_ui(f"mini-player-{mode}", "Not playing", "尚未播放",
                      "Not playing · Open player", "尚未播放 · 点击打开播放器"))
        assert_ui(f"fullscreen-player-{mode}", "Queue", "队列")
        assert_ui(f"fullscreen-player-{mode}", "Lyrics", "歌词")
        image = adb("exec-out", "screencap", "-p")
        if not image.startswith(b"\x89PNG\r\n\x1a\n"):
            raise AssertionError(f"{mode} player screenshot is not a PNG")
        (EVIDENCE / f"player-{mode}.png").write_bytes(image)
        record(f"Full-screen player screenshot captured in {mode} theme on emulator")
    adb("shell", "cmd", "uimode", "night", "no")
    adb("shell", "am", "force-stop", PKG)
    start()


def verify_audio():
    create_music_fixture()
    tap(assert_ui("nav-library", "Library", "音乐库"))
    tap(assert_ui("scan-button", "Scan local", "扫描本地"))
    tap(assert_ui("local-track", "GlobalAuditTone", "GlobalAuditTone.wav"))
    controls("local-playing", 3)
    record("Local WAV generated for the test was opened and entered PLAYING state")
    adb("shell", "input", "keyevent", "KEYCODE_SLEEP")
    controls("screen-off-playing", 3)
    adb("shell", "input", "keyevent", "KEYCODE_MEDIA_PAUSE")
    controls("media-key-paused", 2)
    record("Media session kept playing with the emulator screen off and responded to MEDIA_PAUSE")
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "am", "force-stop", PKG)
    start()
    checkpoint = adb("shell", "run-as", PKG, "cat", "shared_prefs/music_playback.xml").decode()
    if "GlobalAuditTone" not in checkpoint:
        raise AssertionError("No local test track in the playback checkpoint")
    for node in dump("restored-queue"):
        if "GlobalAuditTone" in node.get("text", "") and ("Paused" in node.get("text", "") or "暂停" in node.get("text", "")):
            record("Playback checkpoint and paused state restored after force-stop")
            return
    raise AssertionError("Restored paused track is absent from the mini player")


def main(apk):
    EVIDENCE.mkdir(exist_ok=True)
    try:
        adb("install", "--no-streaming", "-r", apk, timeout=180)
        adb("shell", "wm", "dismiss-keyguard")
        start()
        assert_ui("portrait", "Global Music", "全球音乐")
        record("Android emulator APK test install and foreground launch passed")
        capture_player()
        tap(assert_ui("nav-search", "Search", "搜索"))
        assert_ui("search-category", "Songs", "歌曲")
        assert_ui("search-category", "Albums", "专辑")
        record("Unified search categories appeared")
        adb("shell", "input", "keyevent", "4")
        adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
        adb("shell", "settings", "put", "system", "user_rotation", "1")
        time.sleep(3)
        assert_ui("landscape", "Global Music", "全球音乐")
        record("Landscape activity recreated and rendered")
        adb("shell", "settings", "put", "system", "user_rotation", "0")
        adb("shell", "am", "force-stop", PKG)
        start()
        assert_ui("after-force-stop", "Global Music", "全球音乐")
        record("App force-stopped and relaunched")
        verify_audio()
    except (AssertionError, subprocess.CalledProcessError, subprocess.TimeoutExpired) as error:
        record(f"{type(error).__name__}: {error}")
        if isinstance(error, (subprocess.CalledProcessError, subprocess.TimeoutExpired)):
            record(f"adb stderr: {(error.stderr or b'').decode(errors='replace')}")
        raise
    finally:
        for command, file in [(("shell", "dumpsys", "activity", "activities"), "activities.txt"),
                              (("logcat", "-d", "-t", "120", "-s", "ActivityTaskManager:W", "ActivityManager:W"), "activity-manager.txt")]:
            try:
                (EVIDENCE / file).write_bytes(adb(*command, timeout=15))
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
                pass
        try:
            (EVIDENCE / "android-runtime.txt").write_bytes(adb("logcat", "-d", "-s", "AndroidRuntime:E", timeout=20))
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
            (EVIDENCE / "logcat-unavailable.txt").write_text("adb could not collect runtime logs.\n")


if __name__ == "__main__":
    main(sys.argv[1])
