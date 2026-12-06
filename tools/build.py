"""Package the shared extension for Firefox or Chromium."""
import argparse
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

root = Path(__file__).resolve().parents[1]
source = root / "extension"
dist = root / "dist"


def build(target):
    manifest = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
    version = manifest["version"]
    if target == "chromium":
        manifest["manifest_version"] = 3
        manifest["minimum_chrome_version"] = "120"
        manifest.pop("browser_specific_settings")
        manifest.pop("sidebar_action")
        manifest["background"] = {"service_worker": "background.js"}
        manifest["host_permissions"] = [
            permission for permission in manifest["permissions"] if permission.startswith("https://")
        ]
        manifest["permissions"] = [
            permission for permission in manifest["permissions"] if permission not in manifest["host_permissions"]
        ]
        manifest["content_security_policy"] = {"extension_pages": manifest["content_security_policy"]}
        manifest["web_accessible_resources"] = [{
            "resources": manifest["web_accessible_resources"],
            "matches": manifest["content_scripts"][-1]["matches"],
        }]
        manifest["icons"] = {str(size): f"chromium-icons/icon-{size}.png" for size in (16, 32, 48, 128)}
        artifact = dist / f"alternate-player-ng-chromium-{version}.zip"
    else:
        artifact = dist / f"alternate-player-ng-{version}.xpi"

    dist.mkdir(exist_ok=True)
    with ZipFile(artifact, "w") as archive:
        for path in sorted(source.rglob("*")):
            relative = path.relative_to(source)
            if not path.is_file() or any(
                part.startswith(".") or part == "META-INF" for part in relative.parts
            ):
                continue
            if target == "firefox" and relative.parts[0] == "chromium-icons":
                continue
            if target == "chromium" and relative.as_posix() in ("sidebar.html", "sidebar.js"):
                continue
            entry = ZipInfo(relative.as_posix())
            entry.external_attr = 0o644 << 16
            data = (
                (json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode()
                if target == "chromium" and relative.as_posix() == "manifest.json"
                else path.read_bytes()
            )
            archive.writestr(entry, data, compress_type=ZIP_DEFLATED, compresslevel=9)
    print(artifact)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=("firefox", "chromium", "all"), default="firefox")
    args = parser.parse_args()
    for target in ("firefox", "chromium") if args.target == "all" else (args.target,):
        build(target)
