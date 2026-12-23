#!/usr/bin/env python3
"""Met à jour la carte Private Browser Android dans appli/webpages/desktop.php de proappli.com.

    python3 tools/update_desktop_php.py --file desktop.php --version 0.5.0 \\
        --size-label "10,1 Mo" --release-tag v0.5.0-android

Modifie sur place : lien et libellé de l'APK Android, phrase « Android : version … »,
lien SHA256SUMS-android-…txt et lien des notes de version (tag GitHub).
Les autres contenus de la page (desktop, autres applis) ne sont pas touchés.
"""
from __future__ import annotations

import argparse
import re
from pathlib import Path


def update(text: str, version: str, size_label: str, release_tag: str) -> str:
    # 1) Bouton APK Android : lien, classe et libellé.
    pat_block = re.compile(
        r'(private-browser_)[0-9A-Za-z.\-]+(_android\.apk" class="dl-btn )[a-z]+(">[^<]*?Android \()[^)]*\)(</a>)'
    )
    text, n1 = pat_block.subn(
        rf'\g<1>{version}\g<2>primary\g<3>{version}, {size_label})\g<4>', text, count=1
    )
    # 2) Phrase de la notice : « Android : version 0.4.0 (Android 8 … »
    text, n2 = re.subn(
        r'Android : version [0-9A-Za-z.\-]+ \(Android 8',
        f'Android : version {version} (Android 8',
        text,
        count=1,
    )
    # 3) Lien de la somme SHA-256 Android.
    text, n3 = re.subn(
        r'SHA256SUMS-android-[0-9A-Za-z.\-]+\.txt',
        f'SHA256SUMS-android-{version}.txt',
        text,
        count=1,
    )
    # 4) Lien des notes de version Android (tag GitHub).
    text, n4 = re.subn(
        r'releases/tag/v[0-9A-Za-z.\-]+-android',
        f'releases/tag/{release_tag}',
        text,
        count=1,
    )
    if not (n1 and n2 and n3 and n4):
        raise SystemExit(
            f"desktop.php : motifs Android introuvables (bloc={n1}, version={n2}, sha={n3}, tag={n4})"
        )
    return text


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--file", required=True)
    ap.add_argument("--version", required=True)
    ap.add_argument("--size-label", required=True, help='ex. "10,1 Mo"')
    ap.add_argument("--release-tag", required=True, help="ex. v0.5.0-android")
    a = ap.parse_args()
    p = Path(a.file)
    text = p.read_text(encoding="utf-8")
    new = update(text, a.version, a.size_label, a.release_tag)
    p.write_text(new, encoding="utf-8")
    print(f"{p} : carte Android mise à jour (version {a.version}, {a.size_label}, {a.release_tag})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
