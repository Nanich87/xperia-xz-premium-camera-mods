package local.xzp.tune;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int[] CAMERAS = {R.string.rear, R.string.front};
    private static final int[] TITLES = {R.string.sharpen, R.string.noise_luma, R.string.noise_chroma, R.string.noise_early}; // order of Param
    private static final int N = Param.values().length;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final SeekBar[] bars = new SeekBar[N];
    private final TextView[] labels = new TextView[N];
    private final int[][] want = new int[2][N], now = new int[2][N];
    private byte[][][] sony;                 // [camera][file], null until read
    private int camera;
    private LinearLayout controls;
    private Button apply, reload, reset;
    private TextView status;
    private boolean busy, filling;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        for (int c = 0; c < 2; c++) { Arrays.fill(want[c], 100); Arrays.fill(now[c], -1); }
        int pad = dp(20);
        LinearLayout root = column(); root.setPadding(pad, dp(12), pad, pad);
        root.addView(text(getString(R.string.intro), 14));
        RadioGroup g = new RadioGroup(this); g.setOrientation(LinearLayout.HORIZONTAL); g.setPadding(0, dp(8), 0, 0);
        for (int c = 0; c < 2; c++) {
            RadioButton b = new RadioButton(this); b.setId(c + 1); b.setText(CAMERAS[c]); b.setTextSize(16); b.setMinHeight(dp(48));
            g.addView(b, new RadioGroup.LayoutParams(0, -2, 1));
        }
        g.check(1); g.setOnCheckedChangeListener((x, id) -> { camera = id - 1; fill(); }); root.addView(g);
        controls = column(); root.addView(controls);
        for (final Param p : Param.values()) {
            final int i = p.ordinal();
            labels[i] = text("", 17); labels[i].setPadding(0, dp(12), 0, 0); controls.addView(labels[i]);
            bars[i] = new SeekBar(this); bars[i].setMax(100); bars[i].setProgress(100); bars[i].setMinimumHeight(dp(44)); bars[i].setContentDescription(getString(TITLES[i]));
            bars[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (!filling) { want[camera][i] = v; refresh(); } }
                @Override public void onStartTrackingTouch(SeekBar b) { }
                @Override public void onStopTrackingTouch(SeekBar b) { }
            });
            controls.addView(bars[i]);
        }
        apply = button(getString(R.string.apply), v -> apply());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); root.addView(apply, lp);
        root.addView(button(getString(R.string.open_camera), v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage("com.sonyericsson.android.camera");
            if (i != null) startActivity(i); else status.setText(getString(R.string.no_camera));
        }));
        LinearLayout row = new LinearLayout(this);
        reset = button(getString(R.string.reset), v -> { for (int[] w : want) Arrays.fill(w, 100); fill(); });
        reload = button(getString(R.string.reload), v -> load());
        row.addView(reset, new LinearLayout.LayoutParams(0, -2, 1)); row.addView(reload, new LinearLayout.LayoutParams(0, -2, 1)); root.addView(row);
        status = text("", 15); status.setPadding(0, dp(12), 0, 0); root.addView(status);
        ScrollView s = new ScrollView(this); s.addView(root); setContentView(s);
        load();
    }

    @Override protected void onDestroy() { super.onDestroy(); worker.shutdown(); }

    private static byte[] cat(String path) { return Root.run("cat " + path, null, 15).out; }

    /** Reads what the camera really sees. */
    private static boolean readAll(byte[][][] orig, int[][] to) {
        boolean ok = true;
        for (int c = 0; c < 2; c++) for (int f = 0; f < Param.FILES.length; f++)
            ok &= Param.read(Param.FILES[f], orig[c][f], cat(Scripts.shown(c, Param.FILES[f])), to[c]);
        return ok;
    }

    private void load() {
        setBusy(true, getString(R.string.reading));
        worker.execute(() -> {
            int code = Root.run(Scripts.check(), null, 45).code; String m = null; boolean known = false;
            final byte[][][] orig = new byte[2][Param.FILES.length][]; final int[][] found = new int[2][N];
            for (int[] x : found) Arrays.fill(x, -1);
            if (code == 0) {
                for (int c = 0; c < 2; c++) for (int f = 0; f < Param.FILES.length; f++) {
                    orig[c][f] = cat(Scripts.sony(c, Param.FILES[f]));
                    if (!Param.valid(Param.FILES[f], orig[c][f])) m = getString(R.string.damaged);
                }
                if (m == null) known = readAll(orig, found);
            } else if (code == 3) m = getString(R.string.need_module);
            else if (code == 4) m = getString(R.string.not_active);
            else m = getString(R.string.no_root);
            final String problem = m; final boolean ours = known;
            runOnUiThread(() -> {
                sony = problem == null ? orig : null;
                for (int c = 0; c < 2; c++) for (int i = 0; i < N; i++) { now[c][i] = found[c][i]; want[c][i] = found[c][i] < 0 ? 100 : found[c][i]; }
                fill(); setBusy(false, problem != null ? problem : ours ? getString(R.string.ready) : getString(R.string.unknown));
            });
        });
    }

    private void apply() {
        final int[][] w = {want[0].clone(), want[1].clone()}; final byte[][][] orig = sony;
        setBusy(true, getString(R.string.applying));
        worker.execute(() -> {
            String m = null; boolean factory = true;
            if (Root.run(Scripts.check(), null, 45).code != 0) m = getString(R.string.unavailable);
            for (int c = 0; c < 2; c++) {
                for (int k : w[c]) factory &= k == 100;
                for (int f = 0; f < Param.FILES.length && m == null; f++) {
                    byte[] b = Param.build(Param.FILES[f], orig[c][f], w[c]); String to = Scripts.fresh(c, Param.FILES[f]);
                    if (Root.run("cat > " + to, b, 15).code != 0 || !Arrays.equals(b, cat(to))) m = getString(R.string.write_failed);
                }
            }
            if (m == null) {
                int code = Root.run(Scripts.apply(factory ? "sony" : "custom"), null, 60).code;
                m = code == 0 ? getString(R.string.applied) : code == 5 ? getString(R.string.undone)
                        : getString(R.string.no_return);
            }
            final int[][] found = new int[2][N]; readAll(orig, found);
            final String message = m;
            runOnUiThread(() -> { for (int c = 0; c < 2; c++) System.arraycopy(found[c], 0, now[c], 0, N); setBusy(false, message); });
        });
    }

    private void setBusy(boolean b, String message) { busy = b; status.setText(message); refresh(); }

    private void fill() { filling = true; for (int i = 0; i < N; i++) bars[i].setProgress(want[camera][i]); filling = false; refresh(); }

    private void refresh() {
        boolean ready = !busy && sony != null;
        for (Param p : Param.values()) {
            int i = p.ordinal(), v = want[camera][i], n = now[camera][i];
            String t = getString(TITLES[i]);
            labels[i].setText(sony == null ? getString(R.string.no_data, t) : n < 0 || n == v ? getString(R.string.value, t, v) : getString(R.string.value_now, t, v, n));
            labels[i].setEnabled(ready); bars[i].setEnabled(ready);
        }
        apply.setEnabled(ready && !Arrays.deepEquals(want, now)); reset.setEnabled(ready); reload.setEnabled(!busy);
    }

    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, int sp) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); return t; }
    private Button button(String s, View.OnClickListener l) { Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(l); return b; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
