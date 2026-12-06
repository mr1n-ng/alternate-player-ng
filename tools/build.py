"""Package the unpacked Firefox extension without original signing metadata."""
from pathlib import Path
import json
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

root = Path(__file__).resolve().parents[1]
source = root / "extension"
manifest = json.loads((source / "manifest.json").read_text(encoding="utf-8"))
artifact = root / "dist" / f"alternate-player-ng-{manifest['version']}.xpi"
artifact.parent.mkdir(exist_ok=True)
with ZipFile(artifact, "w") as archive:
    for path in sorted(source.rglob("*")):
        relative = path.relative_to(source)
        if path.is_file() and all(not part.startswith(".") and part != "META-INF" for part in relative.parts):
            entry = ZipInfo(relative.as_posix())
            entry.external_attr = 0o644 << 16
            archive.writestr(entry, path.read_bytes(), compress_type=ZIP_DEFLATED, compresslevel=9)
print(artifact)
