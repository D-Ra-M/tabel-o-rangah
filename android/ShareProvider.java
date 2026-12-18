package ru.dram.tabel;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public class ShareProvider extends ContentProvider {
    static File directory(Context context) {
        return new File(context.getCacheDir(), "outgoing");
    }

    static void expire(Context context) {
        File[] files = directory(context).listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - 86400000L;
        for (File file : files) if (file.lastModified() < cutoff) file.delete();
    }

    private File resolve(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null || !name.matches("Tabel-[a-zA-Z0-9-]+[.]json")) throw new SecurityException();
        File file = new File(directory(getContext()), name);
        if (file.lastModified() < System.currentTimeMillis() - 86400000L) {
            file.delete();
            throw new SecurityException("Expired share");
        }
        return file;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return "application/json"; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new SecurityException();
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] fields, String where, String[] args, String order) {
        File file = resolve(uri);
        if (fields == null) fields = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        String display = uri.getQueryParameter("name");
        if (display == null || display.contains("/") || !display.endsWith(".json")) display = file.getName();
        MatrixCursor cursor = new MatrixCursor(fields);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String field : fields) {
            if (OpenableColumns.DISPLAY_NAME.equals(field)) row.add(display);
            else if (OpenableColumns.SIZE.equals(field)) row.add(file.length());
            else row.add(null);
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String w, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String w, String[] a) { throw new UnsupportedOperationException(); }
}
