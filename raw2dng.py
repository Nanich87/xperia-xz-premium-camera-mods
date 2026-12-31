#!/usr/bin/env python3
"""Extract the RAW block appended by the XZ Premium camera library to a JPEG and write a DNG.
usage: raw2dng.py photo.jpg [out.dng] [--black 64] [--cfa auto] [--stride BYTES] [--dump] [--strip]
--strip: after the DNG is written and verified, remove the RAW block from the JPEG (cannot be undone)"""
import sys, struct, argparse, os, shutil, io
import numpy as np
HDR = 0x18e4
def find(b):
    i = b.find(b"RAW\0")
    while i >= 0:
        if len(b) >= i + 20:
            total, hdr, w, h = struct.unpack_from("<4I", b, i + 4)
            if hdr == HDR and 500 < w < 10000 and 500 < h < 10000: return i, total - hdr, w, h
        i = b.find(b"RAW\0", i + 1)
    return None
def unpack10(buf, w, h, stride):
    a = np.frombuffer(buf, np.uint8, stride * h).reshape(h, stride)[:, :w * 5 // 4].reshape(h, w // 4, 5).astype(np.uint16)
    out = np.empty((h, w), np.uint16)
    for k in range(4): out[:, k::4] = (a[:, :, k] << 2) | ((a[:, :, 4] >> (2 * k)) & 3)
    return out
# Sony's own colour matrices (white balanced sensor RGB -> linear sRGB), read from the phone:
# /vendor/camera/<sensor>/hal_ctrl_platform_eccc.dat, third of three; the camera reported the SOI20BS2 one in daylight.
# Second item: R and B gains for D65. Rear: estimated from Sony's colour temperature table and 3 photos. Front: a guess.
SENSORS = {
    b"SOI20BS2": ([[1.149, -.121, -.028], [-.177, 1.173, .004], [-.043, -.173, 1.216]], (1.92, 1.565)),
    b"SEM13BS1": ([[1.299, -.169, -.130], [-.009, 1.069, -.060], [0, -.121, 1.121]], (1.92, 1.565))}
XYZ2RGB = np.array([[3.2405, -1.5371, -.4985], [-.9693, 1.8760, .0416], [.0556, -.2040, 1.0572]])
def color_matrix(header):
    """DNG ColorMatrix (XYZ D65 -> sensor RGB) for the sensor named in the RAW header."""
    for name, (m, (gr, gb)) in SENSORS.items():
        if name in header:
            c = np.linalg.inv(np.array(m) @ np.diag([gr, 1, gb])) @ XYZ2RGB
            return name.decode(), c / (c @ [.9505, 1, 1.089]).max()
    return None, XYZ2RGB
def jpeg_wb(jpeg, im, black, cfa):
    """Sensor RGB of what the camera rendered as grey, from the JPEG in the same file; None if it cannot be told."""
    try: from PIL import Image
    except ImportError: return None
    try: j = Image.open(io.BytesIO(jpeg)).convert("RGB")
    except Exception: return None
    h, w = im.shape
    if abs(j.width / j.height - w / h) > .01: return None
    H, W = h // 16, w // 16; p = {}
    for k, c in enumerate(cfa):
        x = im[k // 2::2, k % 2::2][:H * 8, :W * 8].reshape(H, 8, W, 8).astype(np.float32); p.setdefault(c, []).append(x.mean((1, 3)) - black)
    q = np.stack([np.mean(p[c], 0) for c in "RGB"], -1); j = np.asarray(j.resize((W, H), Image.BOX)).astype(float)
    best = max((j[::a, ::b] for a in (1, -1) for b in (1, -1)), key=lambda v: np.corrcoef(np.sqrt(np.clip(q[..., 1], 0, None)).ravel(), v[..., 1].ravel())[0, 1])
    if np.corrcoef(np.sqrt(np.clip(q[..., 1], 0, None)).ravel(), best[..., 1].ravel())[0, 1] < .7: return None
    s = np.s_[H // 5:-(H // 5), W // 5:-(W // 5)]; q = q[s].reshape(-1, 3); v = best[s].reshape(-1, 3)
    m = (np.ptp(v, axis=1) < 6) & (v.mean(1) > 50) & (v.mean(1) < 215) & (q.max(1) < 850) & (q.min(1) > 15)
    if m.sum() < 200: return None
    q = q[m]; return [float(np.median(q[:, 0] / q[:, 1])), 1.0, float(np.median(q[:, 2] / q[:, 1]))]
def jpeg_exif(jpeg, w, h):
    """Shooting data to copy into the DNG: (orientation, date, {tag: (type, values)}). No GPS and no maker note."""
    try:
        from PIL import Image
        j = Image.open(io.BytesIO(jpeg)); e = j.getexif(); x = e.get_ifd(0x8769)
    except Exception: return 1, None, {}
    out = {}
    # exposure time, aperture, ISO, date taken / digitized, time zone, exposure bias, metering, flash, focal length
    for tag, typ in ((33434, 5), (33437, 5), (34855, 3), (36867, 2), (36868, 2), (36881, 2), (37380, 10), (37383, 3), (37385, 3), (37386, 5)):
        v = x.get(tag)
        try:
            if v is None: continue
            if typ == 2: out[tag] = (typ, str(v))
            elif typ == 3: out[tag] = (typ, [int(v[0] if isinstance(v, tuple) else v)])
            else: out[tag] = (typ, [(int(v.numerator), int(v.denominator))])
        except (TypeError, ValueError, AttributeError): pass
    o = e.get(274, 1); same = j.size == (w, h)
    return (o if same and o in range(1, 9) else 1), e.get(306), out
def dng(path, im, black, cfa, neutral, m, exif=(1, None, {})):
    h, w = im.shape; T = {1: "B", 2: "s", 3: "H", 4: "I", 5: "II", 10: "ii"}; ents = []
    def add(tag, typ, vals):
        if typ == 2: raw = vals.encode() + b"\0"; n = len(raw)
        else:
            n = len(vals); raw = b"".join(struct.pack("<" + T[typ], *(v if isinstance(v, tuple) else (v,))) for v in vals)
        ents.append((tag, typ, n, raw))
    f = lambda x: (int(round(x * 10000)), 10000)
    add(254, 4, [0]); add(256, 4, [w]); add(257, 4, [h]); add(258, 3, [16]); add(259, 3, [1]); add(262, 3, [32803])
    add(271, 2, "Sony"); add(272, 2, "Xperia XZ Premium"); add(273, 4, [0]); add(274, 3, [exif[0]]); add(277, 3, [1])
    add(278, 4, [h]); add(279, 4, [w * h * 2]); add(284, 3, [1]); add(33421, 3, [2, 2])
    add(33422, 1, ["RGB".index(c) for c in cfa]); add(50706, 1, [1, 4, 0, 0]); add(50707, 1, [1, 1, 0, 0])
    add(50708, 2, "Sony Xperia XZ Premium"); add(50714, 4, [black]); add(50717, 4, [1023])
    add(50721, 10, [f(x) for x in np.ravel(m)]); add(50728, 5, [f(x) for x in neutral]); add(50778, 3, [21])
    if exif[1]: add(306, 2, str(exif[1]))
    main_ents = ents; ents = []
    for t, (y, v) in exif[2].items(): add(t, y, v)
    sub = b""
    if ents:
        main_ents.append((34665, 4, 1, b"\0\0\0\0"))
        exif_at = 8 + 2 + 12 * len(main_ents) + 4; sub, tail, _ = ifd_bytes(ents, exif_at); sub += tail
        k = [e[0] for e in main_ents].index(34665); main_ents[k] = (34665, 4, 1, struct.pack("<I", exif_at))
    ents = main_ents; ifd, extra, fix = ifd_bytes(ents, 8, len(sub)); pos = 8 + len(ifd) + len(sub)
    ifd = ifd[:fix] + struct.pack("<I", pos + len(extra)) + ifd[fix + 4:]
    with open(path, "wb") as o:
        o.write(b"II*\0" + struct.pack("<I", 8) + ifd + sub + extra); im.astype("<u2").tofile(o)
def ifd_bytes(ents, at, gap=0):
    """One TIFF directory placed at offset `at`: its bytes, the long values that follow it after `gap` bytes, position of tag 273."""
    ents = sorted(ents); pos = at + 2 + 12 * len(ents) + 4 + gap; ifd = struct.pack("<H", len(ents)); extra = b""; fix = None
    for t, y, n, raw in ents:
        if len(raw) <= 4: v = raw.ljust(4, b"\0")
        else:
            v = struct.pack("<I", pos + len(extra)); extra += raw + b"\0" * (len(raw) % 2)
        if t == 273: fix = len(ifd) + 8
        ifd += struct.pack("<HHI", t, y, n) + v
    return ifd + b"\0\0\0\0", extra, fix
def strip(jpg, b, i, end, out, im):
    """Cut the RAW block off the JPEG, only if the DNG on disk holds exactly the same pixels."""
    if b[i - 2:i] != b"\xff\xd9": sys.exit("JPEG not changed: the RAW block does not follow the end of the JPEG")
    if end != len(b): sys.exit("JPEG not changed: there is unknown data after the RAW block")
    with open(out, "r+b") as f: os.fsync(f.fileno())
    n = im.size * 2
    with open(out, "rb") as f:
        f.seek(-n, 2); ok = f.read() == im.astype("<u2").tobytes()
    if not ok: sys.exit("JPEG not changed: the DNG on disk does not match the RAW data")
    st = os.stat(jpg); tmp = jpg + ".tmp"
    with open(tmp, "xb") as f: f.write(b[:i]); f.flush(); os.fsync(f.fileno())
    shutil.copystat(jpg, tmp); os.replace(tmp, jpg)
    print(f"RAW removed from {jpg}: {st.st_size / 1e6:.1f} -> {i / 1e6:.1f} MB")
def main():
    p = argparse.ArgumentParser(); p.add_argument("jpg"); p.add_argument("out", nargs="?")
    p.add_argument("--black", type=int, default=64); p.add_argument("--cfa", default=None, choices=["RGGB", "BGGR", "GRBG", "GBRG"])
    p.add_argument("--stride", type=int); p.add_argument("--dump", action="store_true"); p.add_argument("--strip", action="store_true"); a = p.parse_args()
    b = open(a.jpg, "rb").read(); r = find(b)
    if not r: sys.exit("No RAW block in this file (the app may have stripped it, or the module is not active)")
    i, size, w, h = r; data = b[i + HDR:i + HDR + size]
    print(f"RAW block at {i:#x}: {w}x{h}, {size} bytes declared, {len(data)} present")
    base = os.path.splitext(a.out or a.jpg)[0]
    if a.dump:
        open(base + ".rawhdr", "wb").write(b[i:i + HDR]); open(base + ".raw10", "wb").write(data)
    if len(data) < size: sys.exit("RAW data is truncated: shoot at the highest resolution")
    s = a.stride or w * 5 // 4  # packed rows; the block ends with zero padding
    if w % 4 or not w * 5 // 4 <= s < w * 5 // 4 + 512:
        sys.exit(f"Unexpected layout ({size / h:.1f} bytes per row): use --dump and check the format, or pass --stride")
    if s * h > len(data): sys.exit("--stride is too large for this block")
    im = unpack10(data, w, h, s); print(f"stride {s}, values {im.min()}..{im.max()}, 0.1 percentile {np.percentile(im[::8, ::8], .1):.0f}")
    a.cfa = a.cfa or ("BGGR" if (w, h) == (4160, 3120) else "RGGB")  # front sensor is BGGR, main is RGGB
    ch = {}
    for k, c in enumerate(a.cfa): ch.setdefault(c, []).append(max(float(im[k // 2::2, k % 2::2].mean()) - a.black, 1))
    g = np.mean(ch["G"]); n = [np.mean(ch[c]) / g for c in "RGB"]
    wb = jpeg_wb(b[:i], im, a.black, a.cfa); n = wb or n; name, cm = color_matrix(b[i:i + HDR])
    print(f"white balance {'from the JPEG' if wb else 'from the average colour (rough)'}: R x{n[1] / n[0]:.2f} B x{n[1] / n[2]:.2f}, colour matrix: {name or 'generic'}")
    n = [x / max(n) for x in n]
    out = a.out or base + ".dng"
    if os.path.realpath(out) == os.path.realpath(a.jpg): sys.exit("The output would overwrite the JPEG")
    ex = jpeg_exif(b[:i], w, h); dng(out, im, a.black, a.cfa, n, cm, ex)
    v = {k: t[1][0] for k, t in ex[2].items()}; q = lambda k: v[k][0] / v[k][1] if k in v and v[k][1] else 0
    print(f"shooting data: ISO {v.get(34855, '?')}, f/{q(33437):.1f}, {q(33434):.4f} s, {q(37386):.1f} mm" if v else "no shooting data in the JPEG")
    print("written", out)
    if a.strip:
        strip(a.jpg, b, i, i + HDR + size, out, im)
if __name__ == "__main__": main()
