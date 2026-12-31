package local.xzp.tune;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.TimeUnit;

final class Root {
    static final class Result { int code; byte[] out; }

    /** Runs a command as root, optionally feeding it bytes. Code -1: no root or no answer in time. */
    static Result run(String command, byte[] input, int seconds) {
        Result r = new Result(); r.code = -1; r.out = new byte[0];
        Process p;
        try { p = new ProcessBuilder("su", "-c", command).redirectErrorStream(false).start(); } catch (IOException e) { return r; }
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        Thread reader = copy(p.getInputStream(), buf), errors = copy(p.getErrorStream(), null);
        try {
            try (OutputStream o = p.getOutputStream()) { if (input != null) o.write(input); } catch (IOException ignored) { }
            if (!p.waitFor(seconds, TimeUnit.SECONDS)) { p.destroy(); return r; }
            reader.join(3000); errors.join(1000);
            r.code = p.exitValue(); synchronized (buf) { r.out = buf.toByteArray(); }
        } catch (InterruptedException e) { p.destroy(); Thread.currentThread().interrupt(); }
        return r;
    }

    private static Thread copy(final InputStream in, final ByteArrayOutputStream to) {
        Thread t = new Thread(() -> {
            byte[] b = new byte[65536]; int n;
            try { while ((n = in.read(b)) > 0) if (to != null) synchronized (to) { to.write(b, 0, n); } } catch (IOException ignored) { }
        });
        t.start(); return t;
    }
}
