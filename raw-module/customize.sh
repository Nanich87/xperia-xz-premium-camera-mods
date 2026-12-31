# RAW for the XZ Premium. This package contains no Sony files: the three camera libraries are copied from
# this phone, a few bytes are changed, and every result is compared with a known SHA-256.
VENDOR=/vendor
DEV=$(getprop ro.product.device)
case "$DEV" in
  maple|maple_dsds) ;;
  *) abort "! Not an XZ Premium: $DEV" ;;
esac

sha() { sha256sum "$1" | cut -d' ' -f1; }

# begin <path> <sha256 of the stock file> <sha256 of the patched file>
begin() {
  SRC=$VENDOR/$1; NAME=$1; DST=$MODPATH/system/vendor/$1; WANT=$3
  [ -f "$SRC" ] || abort "! $SRC not found"
  mkdir -p "${DST%/*}"
  cp "$SRC" "$DST" || abort "! Could not copy $1"
  case "$(sha "$DST")" in
    "$2") TODO=1 ;;
    "$3") TODO=0 ;;   # the module is active already, so /vendor shows the patched file
    *) abort "! This ROM has a different $1, nothing installed" ;;
  esac
}

# patch_at <file offset> <new bytes in hex>
patch_at() {
  [ "$TODO" = 1 ] || return 0
  HEX=$2; FMT=
  while [ -n "$HEX" ]; do
    REST=${HEX#??}; FMT="$FMT\\$(printf %03o "0x${HEX%"$REST"}")"; HEX=$REST
  done
  printf "$FMT" | dd of="$DST" bs=1 seek="$1" conv=notrunc 2>/dev/null || abort "! Could not write $NAME"
}

finish() {
  [ "$(sha "$DST")" = "$WANT" ] || abort "! Patching $NAME gave an unexpected result, nothing installed"
}

ui_print "- Patching copies of this phone's camera libraries"

begin lib/libexcal_system.so a945de24df401ce8800bf10da9c171a0a8806fc15707cdcba201f5dbf7656c3d 068b58da4d2003bf4f04bfc63f130a19477f0cb7812d8532c5404dc9aab4d135
patch_at 130500 c0f20031   # RAW reserve in the JPEG buffer: 137 MB -> 50 MB
patch_at 130510 84f8c808   # RAW flag on at start
patch_at 131334 012000bf   # isRawEnabled: skip the debug gate
patch_at 131398 012000bf   # getJpegExtraDataSize: skip the debug gate
patch_at 131942 012000bf   # addRawData: skip the debug gate
patch_at 228830 012000bf   # storeCamCaps: advertise the larger JPEG buffer
patch_at 228798 002800bf   # storeCamCaps: also for the front camera
finish

# Append the RAW block before the JPEG is announced; the stock code does it afterwards, too late.
begin lib/camera/libexcal_req_ctrl_plugin.so 156e0be99999a4feda9ad142fbee96f82877744f4bb2c3886d3a42f5cde9905e 769f35e3b56f2c2c48596c6b676f1fca2a106f483860c15e97be75ba5f4834d1
patch_at 101776 43e0  # go to the RAW step first
patch_at 101912 17e0  # skip the old, late call
patch_at 101914 696bb94211d198f8000070b1d8f8060005f18803012808bf7c33d3e9000220b91ab108f11a0010f014ff6a68a4e700bf  # the RAW step, see docs/how-it-works.md
finish

# Use the RAW ports only for snapshots; otherwise the second photo hangs the camera.
begin lib/camera/libexcal_hal_ctrl_plugin.so b03c2bc3e0ee29b8c8c8bdaa54080930ae1ea785229f33b4bb3d85b13db15f98 cc69875c5ce9aaf94843b65385d37348362c6aaa070ff13698ef4fca80a0cbe9
patch_at 139482 0e0e  # openCammwPorts, ports 30 and 31
patch_at 140584 1212  # closeCammwPorts, ports 30 and 31
finish

set_perm_recursive "$MODPATH" 0 0 0755 0644
for f in lib/libexcal_system.so lib/camera/libexcal_req_ctrl_plugin.so lib/camera/libexcal_hal_ctrl_plugin.so; do
  set_perm "$MODPATH/system/vendor/$f" 0 0 0644 u:object_r:vendor_file:s0
done
ui_print "- RAW module ready. Reboot to activate."
