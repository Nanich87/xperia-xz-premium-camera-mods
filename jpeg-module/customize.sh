# JPEG tuning for the XZ Premium. This package contains no Sony files: the settings are copied from this phone.
VENDOR=/vendor
OLD=/data/adb/modules/xzp_sharpen
case "$(getprop ro.product.device)" in
  maple|maple_dsds) ;;
  *) abort "! Not an XZ Premium" ;;
esac
KEPT=
FILES=$(cut -d' ' -f2 "$MODPATH/sums.txt")
for f in $FILES; do
  H=$(grep " $f\$" "$MODPATH/sums.txt" | cut -d' ' -f1)
  V=$VENDOR/camera/$f; S=$MODPATH/sony/$f; A=$MODPATH/system/vendor/camera/$f; O=$OLD/system/vendor/camera/$f
  [ -f "$V" ] || abort "! $V not found"
  mkdir -p "${S%/*}" "${A%/*}"
  # the stock file: from /vendor, or from our installed module when that one is active and covers /vendor
  cp "$V" "$S"
  if [ "$(sha256sum "$S" | cut -d' ' -f1)" != "$H" ]; then
    [ -f "$OLD/sony/$f" ] && [ -f "$O" ] && [ "$(stat -c %d:%i "$O")" = "$(stat -c %d:%i "$V")" ] || abort "! This ROM has a different $f, nothing installed"
    cp "$OLD/sony/$f" "$S"
    [ "$(sha256sum "$S" | cut -d' ' -f1)" = "$H" ] || abort "! The installed module has a damaged $f. Remove it, reboot and try again."
    [ "$(stat -c %s "$O")" = "$(stat -c %s "$S")" ] || abort "! The installed module has a damaged $f. Remove it, reboot and try again."
    cp "$O" "$A"; KEPT=1
  else
    cp "$S" "$A"
  fi
  [ -s "$A" ] || abort "! Could not copy $f"
done
[ -n "$KEPT" ] && sed -i 's/^description=\[[a-z]*\]/description=[custom]/' "$MODPATH/module.prop"
set_perm_recursive "$MODPATH" 0 0 0755 0644
for f in $FILES; do set_perm "$MODPATH/system/vendor/camera/$f" 0 0 0644 u:object_r:vendor_file:s0; done
[ -n "$KEPT" ] && ui_print "- Your current values are kept." || ui_print "- Installed with the stock values."
ui_print "- Reboot, then use the XZP Tune app."
