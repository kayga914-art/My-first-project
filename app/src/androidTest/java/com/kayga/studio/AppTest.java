package com.kayga.studio;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import androidx.media3.transformer.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class AppTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private File asset(String name, File dir) throws Exception {
        File f = new File(dir, name);
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open(name);
             OutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return f;
    }

    private Project photo() throws Exception {
        Project p = Project.create(app, "photo");
        Bitmap b = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.RED);
        try (OutputStream out = new FileOutputStream(p.file("src"))) { b.compress(Bitmap.CompressFormat.PNG, 100, out); }
        p.data.put("source", "src");
        p.save();
        return p;
    }

    @Test public void homeAndPhotoEditorOpen() throws Exception {
        try (ActivityScenario<MainActivity> s = ActivityScenario.launch(MainActivity.class)) {
            s.onActivity(a -> assertFalse(a.isFinishing()));
        }
        Project p = photo();
        Intent i = new Intent(app, PhotoActivity.class).putExtra("dir", p.dir.getName());
        try (ActivityScenario<PhotoActivity> s = ActivityScenario.launch(i)) {
            Thread.sleep(1500);
            s.onActivity(a -> assertFalse(a.isFinishing()));
        }
        p.delete();
    }

    @Test public void videoEditorOpens() throws Exception {
        Project p = Project.create(app, "video");
        p.data.put("clips", new JSONArray().put(VideoExporter.newClip(asset("clip.mp4", p.dir))));
        p.save();
        Intent i = new Intent(app, VideoActivity.class).putExtra("dir", p.dir.getName());
        try (ActivityScenario<VideoActivity> s = ActivityScenario.launch(i)) {
            Thread.sleep(3000);
            s.onActivity(a -> assertFalse(a.isFinishing()));
        }
        p.delete();
    }

    @Test public void photoEditsAndSavesToGallery() throws Exception {
        Project p = photo();
        JSONObject edit = new JSONObject().put("rot", 1).put("brightness", 10).put("contrast", 20)
                .put("sharpness", 50).put("blur", 10).put("focus", 30).put("filter", 4).put("frame", 3)
                .put("crop", new JSONArray().put(0).put(0).put(0.5).put(0.5));
        Bitmap out = PhotoRenderer.export(p.file("src"), edit);
        assertEquals(150, out.getWidth());
        assertEquals(200, out.getHeight());
        Uri uri = Gallery.save(app, "image/png", "kayga_test.png",
                o -> out.compress(Bitmap.CompressFormat.PNG, 100, o));
        try (InputStream in = app.getContentResolver().openInputStream(uri)) { assertTrue(in.read() >= 0); }
        app.getContentResolver().delete(uri, null, null);
        p.delete();
    }

    @Test public void videoExports() throws Exception {
        Project p = Project.create(app, "video");
        File clip = asset("clip.mp4", p.dir);
        asset("music.m4a", p.dir);
        JSONObject a = VideoExporter.newClip(clip).put("end", 2000).put("filter", 1).put("text", "KAYGA");
        JSONObject b = VideoExporter.newClip(clip).put("start", 1000).put("speed", 2.0).put("volume", 50);
        p.data.put("clips", new JSONArray().put(a).put(b)).put("music", "music.m4a").put("aspect", "9:16");
        File out = new File(app.getCacheDir(), "test.mp4");
        out.delete();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try {
                VideoExporter.start(app, p.dir, p.data, false, out, new Transformer.Listener() {
                    @Override public void onCompleted(Composition c, ExportResult r) { done.countDown(); }
                    @Override public void onError(Composition c, ExportResult r, ExportException e) {
                        error.set(e);
                        done.countDown();
                    }
                });
            } catch (Exception e) { error.set(e); done.countDown(); }
        });
        assertTrue("export timed out", done.await(180, TimeUnit.SECONDS));
        if (error.get() != null) throw error.get();
        long ms = VideoExporter.duration(out);
        assertTrue("duration " + ms, ms > 2500 && ms < 3600);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(out.getPath());
        assertNotNull(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        r.release();
        p.delete();
    }
}
