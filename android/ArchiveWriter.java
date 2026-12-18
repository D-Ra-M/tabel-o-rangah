package ru.dram.tabel;

import android.net.Uri;
import android.util.Base64;
import java.io.*;

/** Receives ciphertext only. The document picker is shown after the archive is complete. */
final class ArchiveWriter {
    private final MainActivity host;
    private File temp;
    private OutputStream output;

    ArchiveWriter(MainActivity host) { this.host = host; }

    synchronized boolean begin() {
        if (temp != null) return false;
        try {
            temp = File.createTempFile("transfer-", ".tabel", host.getCacheDir());
            output = new BufferedOutputStream(new FileOutputStream(temp));
            return true;
        } catch (IOException e) {
            cancel();
            return false;
        }
    }

    synchronized boolean chunk(String encoded) {
        if (output == null) return false;
        try {
            output.write(Base64.decode(encoded, Base64.NO_WRAP));
            return true;
        } catch (IOException | IllegalArgumentException e) {
            cancel();
            return false;
        }
    }

    synchronized boolean finish() {
        if (output == null) return false;
        try {
            output.close();
            output = null;
            host.runOnUiThread(host::pickArchiveDestination);
            return true;
        } catch (IOException e) {
            cancel();
            return false;
        }
    }

    synchronized void cancel() {
        if (output != null) try { output.close(); } catch (IOException ignored) { }
        output = null;
        if (temp != null) temp.delete();
        temp = null;
    }

    synchronized void deliver(Uri target) {
        File source = temp;
        if (source == null || target == null || output != null) {
            if (source == null && target != null) host.message("Повторите сохранение архива");
            cancel();
            return;
        }
        temp = null;
        new Thread(() -> {
            try {
                try (InputStream input = new FileInputStream(source);
                     OutputStream out = host.getContentResolver().openOutputStream(target, "wt")) {
                    if (out == null) throw new IOException();
                    byte[] buffer = new byte[65536];
                    int size;
                    while ((size = input.read(buffer)) != -1) out.write(buffer, 0, size);
                }
                host.message("Архив сохранён");
            } catch (IOException | RuntimeException e) {
                host.message("Архив не записан. Проверьте свободное место.");
            } finally { source.delete(); }
        }).start();
    }
}
