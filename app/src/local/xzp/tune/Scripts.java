package local.xzp.tune;

/** Shell commands run as root. All of them work only on the module; /vendor itself is never written. */
final class Scripts {
    static final String[] SENSORS = {"SOI20BS2", "SEM13BS1"};
    static String mod = "/data/adb/modules/xzp_sharpen", vendor = "/vendor";

    private static String name(int cam, String file) { return SENSORS[cam] + "/hal_ctrl_platform_" + file + ".dat"; }
    static String active(int cam, String file) { return mod + "/system/vendor/camera/" + name(cam, file); }
    static String shown(int cam, String file) { return vendor + "/camera/" + name(cam, file); }
    static String sony(int cam, String file) { return mod + "/sony/" + name(cam, file); }
    static String fresh(int cam, String file) { return mod + "/new_" + SENSORS[cam] + "_" + file; }
    private static String old(int cam, String file) { return mod + "/old_" + SENSORS[cam] + "_" + file; }

    private interface Line { String of(int cam, String file); }
    private static void each(StringBuilder b, Line l) { for (int c = 0; c < SENSORS.length; c++) for (String f : Param.FILES) b.append(l.of(c, f)).append('\n'); }

    /** 0 installed and mounted; 3 not installed or too old; 4 needs a reboot. */
    static String check() {
        StringBuilder b = new StringBuilder("[ -f " + mod + "/module.prop ] || exit 3\n");
        each(b, (c, f) -> "[ -f " + sony(c, f) + " ] || exit 3");
        each(b, (c, f) -> "[ \"$(stat -c %d:%i " + active(c, f) + ")\" = \"$(stat -c %d:%i " + shown(c, f) + ")\" ] || exit 4");
        return b.append("exit 0\n").toString();
    }

    /** Puts the new files in place and restarts the camera. 0 done; 5 write failed and undone; 6 cameras did not return. */
    static String apply(String label) {
        StringBuilder b = new StringBuilder("am force-stop com.sonyericsson.android.camera\nok=1\n");
        each(b, (c, f) -> "cp " + active(c, f) + " " + old(c, f) + " || exit 5");
        each(b, (c, f) -> "cat " + fresh(c, f) + " > " + active(c, f) + " && cmp -s " + fresh(c, f) + " " + shown(c, f) + " || ok=0");
        b.append("if [ $ok = 0 ]; then\n"); each(b, (c, f) -> "  cat " + old(c, f) + " > " + active(c, f)); b.append("fi\n");
        each(b, (c, f) -> "rm -f " + fresh(c, f) + " " + old(c, f));
        b.append("[ $ok = 1 ] || exit 5\n");
        b.append("sed -i 's/^description=\\[[a-z]*\\]/description=[").append(label).append("]/' ").append(mod).append("/module.prop\n");
        b.append("setprop ctl.restart vendor.somc.hardware.camera-provider-1-0\nsleep 2\nsetprop ctl.restart cameraserver\ni=0\n");
        b.append("while [ $i -lt 15 ]; do\n  sleep 1; i=$((i + 1))\n");
        b.append("  dumpsys media.camera 2>/dev/null | grep -q 'Number of camera devices: 2' && exit 0\ndone\nexit 6\n");
        return b.toString();
    }
}
