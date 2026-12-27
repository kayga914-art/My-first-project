package com.kayga.studio;

import android.content.Context;
import android.net.Uri;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** A saved project: a folder holding project.json and private copies of the imported media. */
final class Project {
    final File dir;
    JSONObject data;

    private Project(File dir, JSONObject data) { this.dir = dir; this.data = data; }

    static File root(Context c) {
        File f = new File(c.getFilesDir(), "projects");
        f.mkdirs();
        return f;
    }

    static Project create(Context c, String type) throws Exception {
        File d = new File(root(c), String.valueOf(System.currentTimeMillis()));
        if (!d.mkdirs()) throw new IOException("Cannot create project");
        JSONObject o = new JSONObject().put("type", type)
                .put("name", type.equals("photo") ? "Photo project" : "Video project");
        Project p = new Project(d, o);
        p.save();
        return p;
    }

    static Project load(File dir) throws Exception {
        byte[] b = Files.readAllBytes(new File(dir, "project.json").toPath());
        return new Project(dir, new JSONObject(new String(b, StandardCharsets.UTF_8)));
    }

    static List<Project> all(Context c) {
        List<Project> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            try { out.add(load(d)); } catch (Exception ignored) { }
        }
        out.sort((a, b) -> Long.compare(b.modified(), a.modified()));
        return out;
    }

    long modified() { return new File(dir, "project.json").lastModified(); }

    void save() {
        try {
            File tmp = new File(dir, "project.tmp");
            Files.write(tmp.toPath(), data.toString().getBytes(StandardCharsets.UTF_8));
            if (!tmp.renameTo(new File(dir, "project.json"))) throw new IOException("rename failed");
        } catch (IOException e) {
            android.util.Log.e("Kayga", "save failed", e);
        }
    }

    /** Copies a picked file into the project so it stays available later. */
    String importMedia(Context c, Uri uri) throws IOException {
        String name = "m" + System.nanoTime();
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(new File(dir, name))) {
            if (in == null) throw new IOException("Cannot open file");
            byte[] buf = new byte[1 << 16];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        return name;
    }

    File file(String name) { return new File(dir, name); }

    void delete() {
        File[] f = dir.listFiles();
        if (f != null) for (File x : f) x.delete();
        dir.delete();
    }
}
