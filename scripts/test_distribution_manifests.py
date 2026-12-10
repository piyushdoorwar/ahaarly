"""UP-09: inspect the actual merged debug manifests after building both flavors."""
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
assert INSTALL in permissions(site) and has_receiver(site)
assert INSTALL not in permissions(play) and not has_receiver(play)
print("UP-09: site and Play manifest separation verified")
