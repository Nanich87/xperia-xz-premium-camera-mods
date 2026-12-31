#!/usr/bin/env python3
"""Pack both Magisk modules into dist/. They contain scripts only, no files from the phone."""
import os, zipfile
HERE = os.path.dirname(os.path.abspath(__file__)); os.makedirs(os.path.join(HERE, "dist"), exist_ok=True)
for folder, name in (("raw-module", "xzp-raw-magisk.zip"), ("jpeg-module", "xzp-tune-magisk.zip")):
    src = os.path.join(HERE, folder); out = os.path.join(HERE, "dist", name)
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for root, dirs, files in os.walk(src):
            dirs.sort()
            for f in sorted(files):
                p = os.path.join(root, f); z.write(p, os.path.relpath(p, src))
    print("written", os.path.relpath(out, HERE))
