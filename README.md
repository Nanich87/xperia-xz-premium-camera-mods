# Camera mods for the Xperia XZ Premium

RAW capture, and control over JPEG sharpening and noise reduction, for the Sony Xperia XZ Premium (G8141 / G8142, `maple` / `maple_dsds`) with the stock Sony camera app on LineageOS.

> **Experimental. Tested on one phone only:** a G8142 with LineageOS 22.1 (unofficial build of 2025-01-15) and Magisk 31.1. The installers check file hashes and refuse any ROM with different camera files. Back up your data and your `boot.img` first. Use at your own risk.

Status: measurements and photo tests below were made with the earlier private builds (RAW 0.5, JPEG 0.2). The current installers (0.6 and 0.3) produce identical library files, but photos with them have not been tested yet.

Not affiliated with or endorsed by Sony. This repository contains no Sony files: the modules copy what they need from your own phone during installation.

## What is inside

| Part | What it does |
|---|---|
| `raw-module/` | Magisk module. The camera library has an unused path that appends sensor data to each JPEG; this enables it. |
| `raw2dng.py` | PC script that turns that data into a DNG. |
| `jpeg-module/` | Magisk module that makes the driver's sharpening and noise settings editable. |
| `app/` | XZP Tune, a small root app with sliders for those settings (English and Bulgarian). |

The two modules are independent. RAW data is taken before sharpening and noise reduction, so the app does not affect it.

## Build

Needs Python 3, a JDK, and Android SDK build-tools and platform (defaults: 35.0.1 and android-34; override with `BUILD_TOOLS`, `PLATFORM`).

    python3 build.py    # dist/xzp-raw-magisk.zip, dist/xzp-tune-magisk.zip
    app/build.sh        # dist/xzp-tune.apk, signed with your Android debug key

## Install

1. Install the module zip(s) in Magisk > Modules and reboot.
2. For JPEG tuning, also install the APK and allow it in Magisk > Superuser.

Disable both modules before you update the ROM.

## Use

**RAW.** Shoot at the highest resolution and copy the file straight from the phone; sharing or editing may drop the RAW data. JPEGs grow from about 5 MB to 35 MB.

    pip install numpy pillow
    python3 raw2dng.py photo.jpg            # writes photo.dng
    python3 raw2dng.py --strip photo.jpg    # then also removes the RAW data from the JPEG

`--strip` cuts the JPEG only after checking the DNG on disk, but it cannot be undone. Colour matrix, white balance and shooting data go into the DNG; GPS does not.

**JPEG.** In XZP Tune pick a camera, move the sliders and tap Apply. 100% is stock, 0% is off. No reboot is needed.

## Measurements

Rear camera, daylight.

- **Sharpening** (detail at a 4-5 pixel period, relative to RAW): stock +51%, half gain +42-45%, off -18%. The effect is not proportional.
- **Noise reduction** (ISO 40, sharpening off, noise in the sky relative to stock):

| Switched off | Fine grain | Coarser grain | Colour speckle |
|---|---|---|---|
| Noise: brightness | +8% | +37% | about the same |
| Noise: colour | +8% | +8% | about 2.6x |
| Noise: early filter | +30% | +14% | about the same |
| all three | +33% | +40% | about 2.5x |

No clear gain in detail was seen at ISO 40. High ISO and the front camera have not been measured.

## Known issues

- 1 of 36 JPEGs taken with the RAW module had a damaged strip (64 zero bytes in the JPEG data); its RAW data was fine. None of 5 without the module had it. The cause is unknown.
- Front camera DNG colours are a guess and untested with a real photo. The black level (64) is an assumption; change it with `--black`.
- Other noise filters (TNR, skin, multi-frame) are not controlled.

## If something goes wrong

- **JPEGs look bad, or the camera does not open after Apply:** Magisk > Modules > XZ Premium JPEG tuning > Action restores the stock values.
- **The camera fails:** disable the module in Magisk and reboot.
- **The phone does not boot:** `adb wait-for-device shell magisk --remove-modules` (removes all modules), or flash your saved `boot.img`.

## More

[How it works](docs/how-it-works.md). Tests: `tests/run.sh STOCK`, where `STOCK` holds copies of your phone's stock files (see the script). Related: [RAW for the Xperia X](https://github.com/Nanich87/xperia-x-camera-mods). MIT licence, for the code in this repository only.
