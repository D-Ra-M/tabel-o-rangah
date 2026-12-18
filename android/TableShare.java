package ru.dram.tabel;

import android.content.Intent;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class TableShare {
    private final MainActivity host;

    TableShare(MainActivity host) { this.host = host; }

    private final java.util.ArrayList<Uri> outgoing = new java.util.ArrayList<>();

    boolean stage(String name, String json, boolean first) {
        File dir = ShareProvider.directory(host);
        if (first) {
            outgoing.clear();
            dir.mkdirs();
            ShareProvider.expire(host);
            try { ShareCleanup.schedule(host); }
            catch (RuntimeException unavailable) { // Cleanup also runs on launch and share.
            }
        }
        try {
            File file = File.createTempFile("Tabel-", ".json", dir);
            try (Writer out = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
                out.write(json);
            }
            String display = name.replaceAll("[^\\p{L}\\p{N} _().-]", "_") + ".json";
            outgoing.add(Uri.parse("content://ru.dram.tabel.share/" + file.getName())
                .buildUpon().appendQueryParameter("name", display).build());
            return true;
        } catch (IOException e) {
            outgoing.clear();
            return false;
        }
    }
    void send() {
        if (outgoing.isEmpty()) return;
        boolean many = outgoing.size() > 1;
        Intent send = new Intent(many ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        send.setType("application/json").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (many) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new java.util.ArrayList<>(outgoing));
        else send.putExtra(Intent.EXTRA_STREAM, outgoing.get(0));
        android.content.ClipData clip = android.content.ClipData.newRawUri("Таблицы", outgoing.get(0));
        for (int i=1; i<outgoing.size(); i++) clip.addItem(new android.content.ClipData.Item(outgoing.get(i)));
        send.setClipData(clip);
        outgoing.clear();
        host.runOnUiThread(() -> {
            try {
                host.startActivity(Intent.createChooser(send, "Поделиться"));
            } catch (RuntimeException error) {
                host.message("Не удалось отправить файлы. Попробуйте выбрать меньше таблиц.");
            }
        });
    }
}
