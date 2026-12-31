package local.xzp.tune;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * One slider: a set of floats in one of Sony's files that is multiplied by percent / 100.
 * Offsets come from CammwCameraBayerPlatform (onInit, updateEdgeEnhancement, updatePostNoiseReduction, updateNoiseReduction).
 * With the feature switched off the driver itself puts 0 in all of these, so 0% is a state it knows.
 */
enum Param {
    SHARPEN("asf_lin", 241224, 24, 603, new int[][]{{193, 257}, {527, 591}}),   // gain, gain_negative
    NOISE_LUMA("nree", 102260, 7888, 156, new int[][]{{20, 26}}),               // denoise_scale_y
    NOISE_CHROMA("nree", 102260, 7888, 156, new int[][]{{26, 32}}),               // denoise_scale_chroma
    NOISE_EARLY("abf", 39224, 24, 98, new int[][]{{81, 82}});             // edge_softness

    static final String[] FILES = {"asf_lin", "nree", "abf"};
    private static final int ROWS = 100;
    final String file;
    private final int size, start, words;
    private final int[][] ranges;

    Param(String file, int size, int start, int words, int[][] ranges) {
        this.file = file; this.size = size; this.start = start; this.words = words; this.ranges = ranges;
    }

    private static ByteBuffer le(byte[] b) { return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); }

    static boolean valid(String file, byte[] b) {
        for (Param p : values()) if (p.file.equals(file))
            return b != null && b.length == p.size && b[0] == 'e' && b[1] == 'x' && b[2] == 'c' && b[3] == 'a' && b[4] == 'l' && b[5] == 0 && le(b).getInt(8) == p.size - 8;
        return false;
    }

    private static float scaled(float v, int percent) {
        if (!(v >= 0 && v < 1000)) throw new IllegalArgumentException("unexpected value");
        return percent == 100 ? v : v * percent / 100f;
    }

    /** Sony's file with the given percentages, indexed by ordinal(); parameters of other files are ignored. */
    static byte[] build(String file, byte[] sony, int[] percent) {
        if (!valid(file, sony)) throw new IllegalArgumentException("unknown file");
        byte[] out = sony.clone(); ByteBuffer o = le(out);
        for (Param p : values()) if (p.file.equals(file)) {
            int k = percent[p.ordinal()];
            if (k < 0 || k > 100) throw new IllegalArgumentException("value outside 0-100");
            for (int r = 0; r < ROWS; r++) for (int[] g : p.ranges) for (int w = g[0]; w < g[1]; w++) {
                int at = p.start + (r * p.words + w) * 4; float v = o.getFloat(at), n = scaled(v, k);
                if (k != 100) o.putFloat(at, n);
            }
        }
        return out;
    }

    private boolean matches(ByteBuffer sony, ByteBuffer now, int percent) {
        for (int r = 0; r < ROWS; r++) for (int[] g : ranges) for (int w = g[0]; w < g[1]; w++) {
            int at = start + (r * words + w) * 4;
            if (Float.floatToRawIntBits(scaled(sony.getFloat(at), percent)) != now.getInt(at)) return false;
        }
        return true;
    }

    /** Fills percent for the parameters of this file; false (and -1 values) if the active file is not one of ours. */
    static boolean read(String file, byte[] sony, byte[] now, int[] percent) {
        for (Param p : values()) if (p.file.equals(file)) percent[p.ordinal()] = -1;
        if (!valid(file, sony) || !valid(file, now)) return false;
        int[] found = percent.clone(); boolean all = true;
        for (Param p : values()) if (p.file.equals(file)) {
            int k = 100; while (k >= 0 && !p.matches(le(sony), le(now), k)) k--;
            found[p.ordinal()] = k; all &= k >= 0;
        }
        if (!all || !Arrays.equals(build(file, sony, found), now)) return false;
        System.arraycopy(found, 0, percent, 0, percent.length); return true;
    }
}
