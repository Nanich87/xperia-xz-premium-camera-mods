#!/system/bin/sh
# Back to Sony's own sharpening and noise reduction
MODDIR=${0%/*}
VENDOR=${VENDOR:-/vendor}
FILES=$(cut -d' ' -f2 "$MODDIR/sums.txt")
for f in $FILES; do
  if ! cmp -s "$MODDIR/system/vendor/camera/$f" "$VENDOR/camera/$f"; then
    echo "! The module is not active yet. Reboot the phone first."; exit 1
  fi
done
echo "- Restoring Sony's values"
am force-stop com.sonyericsson.android.camera
for f in $FILES; do
  cat "$MODDIR/sony/$f" > "$MODDIR/system/vendor/camera/$f"
  cmp -s "$MODDIR/sony/$f" "$VENDOR/camera/$f" || { echo "! Could not restore $f. Disable the module and reboot."; exit 1; }
done
sed -i 's/^description=\[[a-z]*\]/description=[sony]/' "$MODDIR/module.prop"
echo "- Restarting the camera service"
setprop ctl.restart vendor.somc.hardware.camera-provider-1-0
sleep 2
setprop ctl.restart cameraserver
i=0
while [ $i -lt 15 ]; do
  sleep 1; i=$((i + 1))
  if dumpsys media.camera 2>/dev/null | grep -q "Number of camera devices: 2"; then
    echo "- Done. Both cameras are available."; exit 0
  fi
done
echo "! Sony's values are back, but the cameras did not return. Reboot the phone."
exit 1
