package com.kayga.studio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.IOException;
import java.io.OutputStream;

final class Gallery {
    interface Writer { void write(OutputStream out) throws IOException; }

    /** Saves into the phone gallery. No storage permission is needed on Android 10+. */
    static Uri save(Context c, String mime, String name, Writer writer) throws IOException {
        ContentResolver r = c.getContentResolver();
        Uri collection;
        String folder;
        if (mime.startsWith("image")) {
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            folder = "Pictures";
        } else if (mime.startsWith("video")) {
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
            folder = "Movies";
        } else {
            collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            folder = "Music";
        }
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder + "/KAYGA STUDIO");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = r.insert(collection, v);
        if (uri == null) throw new IOException("Cannot create gallery file");
        try (OutputStream out = r.openOutputStream(uri)) {
            if (out == null) throw new IOException("Cannot write gallery file");
            writer.write(out);
        } catch (IOException e) {
            r.delete(uri, null, null);
            throw e;
        }
        v.clear();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        r.update(uri, v, null, null);
        return uri;
    }

    static void share(Activity a, Uri uri, String mime) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", uri));
        a.startActivity(Intent.createChooser(i, "Share to"));
    }

    static void savedDialog(Activity a, Uri uri, String mime) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new android.app.AlertDialog.Builder(a).setTitle("Saved to gallery")
                .setMessage("Folder: KAYGA STUDIO")
                .setPositiveButton("Share", (d, w) -> share(a, uri, mime))
                .setNegativeButton("Done", null).show();
    }
}
