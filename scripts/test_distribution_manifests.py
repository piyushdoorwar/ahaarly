"""UP-09, UP-12, SEC-18: inspect the actual merged debug manifests after building both flavors."""
from pathlib import Path
from xml.etree import ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
BUILD = Path("app/build/intermediates/merged_manifests")
INSTALL = "android.permission.REQUEST_INSTALL_PACKAGES"
RECEIVER = "com.piyushdoorwar.ahaarly.data.update.InstallResultReceiver"
HEALTH_PREFIX = "android.permission.health."
HEALTH_PERMISSIONS = {
    HEALTH_PREFIX + name for name in (
        "WRITE_NUTRITION", "READ_NUTRITION", "WRITE_HYDRATION", "READ_HYDRATION",
        "READ_WEIGHT", "READ_HEIGHT", "READ_STEPS", "READ_ACTIVE_CALORIES_BURNED",
    )
}

# SEC-18: the ways into the app, with the permission a caller needs (None: any app may open it).
# A new line here needs a line in spec/40-security.md SEC-18 first.
WAYS_IN = {
    "com.piyushdoorwar.ahaarly.MainActivity": None,
    "com.piyushdoorwar.ahaarly.ui.privacy.PrivacyActivity": None,
    "com.piyushdoorwar.ahaarly.ViewPermissionUsageActivity": "android.permission.START_VIEW_PERMISSION_USAGE",
}
# Library parts that only the system (or Google Play services) can call: it alone holds these.
SYSTEM_CALLERS = {
    "android.permission.DUMP",
    "android.permission.BIND_JOB_SERVICE",
    "com.google.android.gms.auth.api.signin.permission.REVOCATION_NOTIFICATION",
}
# Declared by the Health Connect library for its own use; nothing of ours is behind it.
LIBRARY_SERVICES = {
    "androidx.health.platform.client.impl.sdkservice.HealthDataSdkService",
}
# Preview and test screens that debugImplementation adds; no release build has them.
DEBUG_ONLY = {
    "androidx.compose.ui.tooling.PreviewActivity",
    "androidx.activity.ComponentActivity",
}
COMPONENTS = ("activity", "activity-alias", "service", "receiver", "provider")

def exported(root):
    """Every exported part of the app and the permission a caller needs."""
    parts = {}
    for kind in COMPONENTS:
        for node in root.findall(f"./application/{kind}"):
            flag = node.get(ANDROID + "exported")
            # Android 12+ refuses an intent filter with no explicit flag, so one is a mistake here.
            assert flag or node.find("intent-filter") is None, node.get(ANDROID + "name")
            if flag == "true":
                parts[node.get(ANDROID + "name")] = node.get(ANDROID + "permission")
    return parts

def unexpected_ways_in(root):
    parts = exported(root)
    missing = {name: permission for name, permission in WAYS_IN.items()
               if name not in parts or parts[name] != permission}
    extra = {name: permission for name, permission in parts.items()
             if name not in WAYS_IN and name not in DEBUG_ONLY | LIBRARY_SERVICES and permission not in SYSTEM_CALLERS}
    return missing, extra

def manifest(variant):
    candidates = list((BUILD / variant).rglob("AndroidManifest.xml"))
    assert candidates, f"No merged manifest for {variant}"
    return ET.parse(candidates[0]).getroot()

def permissions(root):
    return {node.attrib[ANDROID + "name"] for node in root.findall("uses-permission")}

def has_receiver(root):
    return any(node.attrib.get(ANDROID + "name") == RECEIVER
               for node in root.findall("./application/receiver"))

site, play = manifest("siteDebug"), manifest("playDebug")
assert site.attrib["package"] == play.attrib["package"] == "com.piyushdoorwar.ahaarly"
for key in ("versionCode", "versionName"):
    value = site.get(ANDROID + key)
    assert value and value == play.get(ANDROID + key), key
for variant, root in (("site", site), ("play", play)):
    actual = {permission for permission in permissions(root) if permission.startswith(HEALTH_PREFIX)}
    assert actual == HEALTH_PERMISSIONS, (variant, actual)
# UP-12: no flavor installs an APK itself, so neither asks for the install permission.
for variant, root in (("site", site), ("play", play)):
    assert INSTALL not in permissions(root), variant
    assert not has_receiver(root), variant
found = {variant: unexpected_ways_in(root) for variant, root in (("site", site), ("play", play))}
assert not any(missing or extra for missing, extra in found.values()), f"SEC-18 (missing, not on the list): {found}"
print("SEC-18: the exported parts of both flavors are exactly the listed ways in")
print("UP-09, UP-12: site and Play manifests verified; no install permission or receiver")
