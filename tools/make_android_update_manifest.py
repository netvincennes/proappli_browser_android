#!/usr/bin/env python3
"""Crée pb-update-android.json (manifeste de mise à jour signé, produit private-browser-android).

    python3 tools/make_android_update_manifest.py --version 0.2.0 --version-code 3 \\
        --notes "Plein écran, mises à jour automatiques, thèmes…" \\
        --file path/to/private-browser_0.2.0_android.apk

Le fichier est écrit dans dist/pb-update-android.json ; à envoyer, avec l'APK, dans
_resources/downloads/ de proappli.com. La clé privée Ed25519 est lue dans
~/.config/private-browser-release/update-signing-key.pem (même clé que le bureau,
même clé publique intégrée dans UpdateManifest.PUBLIC_KEYS). Le manifeste est relu
et vérifié avant d'être écrit. Ne transmet rien sur Internet.
"""
from __future__ import annotations

import argparse
import base64
import datetime as dt
import hashlib
import json
import re
import sys
from pathlib import Path

KEY = Path.home() / ".config/private-browser-release/update-signing-key.pem"
PUBLIC_KEY = "RyNbUf9K3FFk8Yhe9Vd8xLBfz5fgZPuuxLpY2zUP5eY="  # UpdateManifest.PUBLIC_KEYS
BASE = "https://proappli.com/_resources/downloads/"
PAGE = "https://proappli.com/appli/webpages/desktop.php"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--version", required=True)
    ap.add_argument("--version-code", type=int, required=True)
    ap.add_argument("--notes", default="")
    ap.add_argument("--notes-en", default="")
    ap.add_argument("--file", required=True, metavar="APK=CHEMIN")
    ap.add_argument("--base-url", default=BASE)
    ap.add_argument("--page", default=PAGE)
    ap.add_argument("--key", default=str(KEY))
    ap.add_argument("--out", default="dist/pb-update-android.json")
    a = ap.parse_args()

    if not re.fullmatch(r"\d+\.\d+(\.\d+)?([-.][a-z0-9.]+)?", a.version):
        ap.error("version invalide")
    kind, _, path = a.file.partition("=")
    p = Path(path)
    if kind != "apk" or not p.is_file():
        ap.error("--file apk=CHEMIN attendu")
    files = {
        "apk": {
            "url": a.base_url.rstrip("/") + "/" + p.name,
            "sha256": sha256_file(p),
            "size": p.stat().st_size,
        }
    }
    payload = {
        "product": "private-browser-android",
        "version": a.version,
        "version_code": a.version_code,
        "date": dt.date.today().isoformat(),
        "notes_fr": a.notes,
        "notes_en": a.notes_en,
        "page": a.page,
        "files": files,
    }
    from cryptography.hazmat.primitives.serialization import load_pem_private_key

    key = load_pem_private_key(Path(a.key).read_bytes(), password=None)
    body = json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    sig = key.sign(body)
    raw = (json.dumps(
        {"payload": base64.b64encode(body).decode(), "sig": base64.b64encode(sig).decode()}, indent=1
    ) + "\n").encode("utf-8")

    # Relecture avec la clé publique intégrée à l'application.
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey

    outer = json.loads(raw.decode("utf-8"))
    Ed25519PublicKey.from_public_bytes(base64.b64decode(PUBLIC_KEY)).verify(
        base64.b64decode(outer["sig"]), base64.b64decode(outer["payload"])
    )
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(raw)
    print(f"{out} : version {a.version} (code {a.version_code}), fichier {p.name} ({p.stat().st_size} octets), signature vérifiée")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
