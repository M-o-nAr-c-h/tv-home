package com.home.tvlauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Read-only copy of the notes and to-dos for the kit's uninstall.ps1 on Android 9 and 10, where they are kept in
 * private storage. Guarded in the manifest by android.permission.DUMP, which the ADB shell has and normal apps
 * can't get, so only someone at a PC with ADB access to this TV can read them:
 * {@code content query --uri content://com.home.tvlauncher.export/notes.json} gives name and size (no row when
 * there is none), {@code content read --uri ...} the file itself. Nothing can be written through it.
 */
public final class ExportProvider extends ContentProvider {

    /** The only names served (pure, tested): exactly "notes.json" or "todo.json", with or without a leading /. */
    static String allowed(String path) {
        if (path == null) return null;
        String n = path.startsWith("/") ? path.substring(1) : path;
        return n.equals(Private.NOTES) || n.equals(Private.TODO) ? n : null;
    }

    private File fileFor(Uri uri) throws FileNotFoundException {
        String n = allowed(uri.getPath());
        if (n == null || getContext() == null) throw new FileNotFoundException("not served");
        return Private.file(getContext(), n);
    }

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        MatrixCursor out = new MatrixCursor(new String[]{"name", "size"});
        try {
            File f = fileFor(uri);
            if (f.isFile()) out.addRow(new Object[]{f.getName(), f.length()});
        } catch (FileNotFoundException ignored) { }
        return out;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read only");
        File f = fileFor(uri);
        if (!f.isFile()) throw new FileNotFoundException("none");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) { return "application/json"; }
    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
