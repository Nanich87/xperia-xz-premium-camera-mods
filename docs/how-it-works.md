# How it works

## RAW

The offsets and new bytes are in `raw-module/customize.sh`. They are file offsets into three 32-bit ARM (Thumb) libraries; each result is checked against a SHA-256.

| Library | Change |
|---|---|
| `lib/libexcal_system.so` | turns the RAW path on, skips its debug gates and reserves 50 MB instead of 137 MB in the JPEG buffer, for both cameras |
| `lib/camera/libexcal_req_ctrl_plugin.so` | appends the RAW block before the JPEG is announced; the stock code does it later, so Android would get the length without RAW |
| `lib/camera/libexcal_hal_ctrl_plugin.so` | uses the RAW ports (30, 31) only for snapshots; otherwise the preview opens them again and the next photo hangs |

The RAW step in the second library replaces the old, late call:

    ldr r1,[r5,#0x34]; cmp r1,r7; bne out     only the JPEG buffer
    ldrb r0,[r8]; cbz r0,out                  RAW enabled
    ldr r0,[r8,#6]; add r3,r5,#0x88           capture type
    cmp r0,#1; it eq; addeq r3,#0x7c          the other RAW list
    ldrd r0,r2,[r3]; cbnz r0,out; cbz r2,out  arrived and valid
    add r0,r8,#0x1a; bl Debug::addRawData
    out: ldr r2,[r5,#4]; b back

### File format

The block follows the end of the JPEG: `RAW\0`, then little-endian u32 total size, header size (0x18e4), width and height. The header also names the sensor. The pixels after it are packed RAW10, padded with zeros at the end.

| Camera | Sensor | Size | Bytes per row | Pattern |
|---|---|---|---|---|
| rear | `SOI20BS2` | 5056x3792 | 6320 | RGGB |
| front | `SEM13BS1` | 4160x3120 | 5200 | BGGR |

The colour matrices in `raw2dng.py` were read from `hal_ctrl_platform_eccc.dat` on the phone. The D65 gains are estimates.

## JPEG tuning

The driver reads its settings from `/vendor/camera/<sensor>/hal_ctrl_platform_*.dat` when the camera service starts. Each file has a 24-byte header (`excal\0`, u32 size at offset 8). The tables below have 100 rows of 32-bit floats. The app multiplies the listed words by the percentage; when a feature is off, the driver itself puts 0 there.

| Slider | File | First row at byte | Words per row | Words changed |
|---|---|---|---|---|
| Sharpening | `asf_lin` | 24 | 603 | 193-256, 527-590 |
| Noise: brightness | `nree` | 7888 | 156 | 20-25 |
| Noise: colour | `nree` | 7888 | 156 | 26-31 |
| Noise: early filter | `abf` | 24 | 98 | 81 |

Magisk mounts the module's file over the one in `/vendor`. The app rewrites that file in place, checks that `/vendor` shows the new content and restarts the camera services, so no reboot is needed. If a write fails, the previous files are put back.
