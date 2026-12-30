"""Verify the actual embedded WidgetKit extension in a built app (stdlib only)."""
from pathlib import Path
import plistlib
import sys
import subprocess

app = Path(sys.argv[1])
platform = sys.argv[2]
host = plistlib.loads((app / "Info.plist").read_bytes())
assert host["NSSupportsLiveActivities"] is True
assert host["CFBundleIdentifier"] == "app.carbon.rounds.ios"
widgets = list((app / "PlugIns").glob("*.appex"))
assert len(widgets) == 1, widgets
widget = widgets[0]
info = plistlib.loads((widget / "Info.plist").read_bytes())
assert info["NSExtension"]["NSExtensionPointIdentifier"] == "com.apple.widgetkit-extension"
assert info["CFBundleIdentifier"] == "app.carbon.rounds.ios.widget"
for key in ("CFBundleVersion", "CFBundleShortVersionString", "MinimumOSVersion", "DTPlatformName"):
    assert info[key] == host[key], (key, info.get(key), host.get(key))
assert info["DTPlatformName"] == platform
executable = widget / info["CFBundleExecutable"]
assert executable.is_file()
if platform == "iphoneos":
    assert subprocess.check_output(["xcrun", "lipo", "-archs", str(executable)], text=True).strip() == "arm64"
    assert not (widget / "embedded.mobileprovision").exists()
print("WidgetKit extension verified:", info["CFBundleIdentifier"], platform)
