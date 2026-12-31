package local.xzp.tune;
import java.nio.file.*;
import java.util.*;
/** <original dir> <out dir>: byte logic and sample files; <mod> <vendor> check|apply [label]: prints a root script */
public class LogicTest {
    static void ok(boolean b, String s) { System.out.println((b ? "ok   " : "FAIL ") + s); if (!b) System.exit(1); }
    public static void main(String[] a) throws Exception {
        if (a.length > 2) { Scripts.mod = a[0]; Scripts.vendor = a[1]; System.out.print(a[2].equals("check") ? Scripts.check() : Scripts.apply(a[3])); return; }
        for (String s : Scripts.SENSORS) for (String f : Param.FILES) {
            byte[] o = Files.readAllBytes(Paths.get(a[0], s, "hal_ctrl_platform_" + f + ".dat")); String n = s + " " + f;
            ok(Arrays.equals(Param.build(f, o, new int[]{100, 100, 100, 100}), o), n + " 100% = Sony");
            int bad = 0, amb = 0;
            for (int k = 0; k <= 100; k++) for (int j = 0; j <= 100; j += 9) {
                int[] w = {k, k, j, k}, r = {7, 7, 7, 7}; boolean q = Param.read(f, o, Param.build(f, o, w), r);
                if (!q) bad++; else for (Param p : Param.values()) if (p.file.equals(f) ? r[p.ordinal()] != w[p.ordinal()] : r[p.ordinal()] != 7) amb++;
            }
            ok(bad == 0 && amb == 0, n + " every value read back exactly");
            byte[] x = o.clone(); x[x.length / 2] ^= 1; int[] r = {5, 5, 5, 5}; ok(!Param.read(f, o, x, r), n + " foreign file recognised");
            ok(!Param.read(f, o, new byte[0], r) && !Param.read(f, new byte[9], o, r), n + " empty input");
            for (int k : new int[]{0, 40}) Files.write(Paths.get(a[1], s + "." + f + "." + k), Param.build(f, o, new int[]{k, k, 100 - k, k}));
        }
    }
}
