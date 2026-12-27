package com.kayga.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;

public class MainActivity extends Activity {
    private static final int PICK_PHOTO = 1, PICK_VIDEO = 2;
    private LinearLayout list;
    private String query = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    private void build() {
        Ui.bars(this);
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        int p = Ui.dp(this, 16);
        root.setPadding(p, p, p, 0);

        LinearLayout header = Ui.row(this);
        TextView title = Ui.text(this, "KAYGA STUDIO", 24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(Ui.button(this, Ui.dark(this) ? "☀️" : "🌙", false, () -> {
            getSharedPreferences("ui", 0).edit().putBoolean("dark", !Ui.dark(this)).apply();
            build();
            refresh();
        }));
        root.addView(header);

        root.addView(card("🖼️  Photo Editor", "New photo project", () -> pick("image/*", PICK_PHOTO)));
        root.addView(card("🎬  Video Editor", "New video project", () -> pick("video/*", PICK_VIDEO)));

        EditText search = new EditText(this);
        search.setHint("Search projects");
        search.setSingleLine();
        search.setTextColor(Ui.fg(this));
        search.setHintTextColor(0xFF888894);
        search.setText(query);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { query = s.toString(); refresh(); }
            public void afterTextChanged(Editable s) {}
        });
        root.addView(search);
        root.addView(Ui.text(this, "Recent projects", 16));

        list = Ui.column(this);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }

    private View card(String title, String sub, Runnable r) {
        LinearLayout c = Ui.column(this);
        c.setBackground(Ui.round(this, Ui.PURPLE, Ui.BLUE));
        int p = Ui.dp(this, 18);
        c.setPadding(p, p, p, p);
        TextView a = Ui.text(this, title, 19), s = Ui.text(this, "+ " + sub, 13);
        a.setTextColor(-1);
        s.setTextColor(-1);
        c.addView(a);
        c.addView(s);
        c.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 12);
        c.setLayoutParams(lp);
        return c;
    }

    private void pick(String type, int code) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
        try { startActivityForResult(i, code); }
        catch (Exception e) { Ui.toast(this, "No file picker available"); }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Ui.toast(this, "Importing…");
        new Thread(() -> {
            Project p = null;
            try {
                p = Project.create(this, code == PICK_PHOTO ? "photo" : "video");
                String name = p.importMedia(this, data.getData());
                if (code == PICK_PHOTO) p.data.put("source", name);
                else p.data.put("clips", new JSONArray().put(VideoExporter.newClip(p.file(name))));
                p.save();
                Project done = p;
                runOnUiThread(() -> open(done));
            } catch (Exception e) {
                if (p != null) p.delete();
                runOnUiThread(() -> Ui.toast(this, "Import failed: " + e.getMessage()));
            }
        }).start();
    }

    private void open(Project p) {
        Class<?> c = p.data.optString("type").equals("photo") ? PhotoActivity.class : VideoActivity.class;
        startActivity(new Intent(this, c).putExtra("dir", p.dir.getName()));
    }

    private void refresh() {
        if (list == null) return;
        list.removeAllViews();
        for (Project p : Project.all(this)) {
            String name = p.data.optString("name");
            if (!name.toLowerCase().contains(query.toLowerCase())) continue;
            LinearLayout row = Ui.row(this);
            row.setBackground(Ui.round(this, Ui.card(this)));
            int pad = Ui.dp(this, 10);
            row.setPadding(pad, pad, pad, pad);
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            row.addView(img, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
            thumbnail(p, img);
            TextView t = Ui.text(this, name + "\n" + android.text.format.DateUtils.getRelativeTimeSpanString(p.modified()), 14);
            t.setPadding(pad, 0, 0, 0);
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(Ui.button(this, "⋮", false, () -> menu(p)));
            row.setOnClickListener(v -> open(p));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = pad;
            list.addView(row, lp);
        }
        if (list.getChildCount() == 0) {
            TextView t = Ui.text(this, query.isEmpty() ? "No projects yet. Start with a photo or a video." : "Nothing found.", 14);
            t.setGravity(Gravity.CENTER);
            list.addView(t);
        }
    }

    private void thumbnail(Project p, ImageView img) {
        new Thread(() -> {
            Bitmap b = null;
            try {
                if (p.data.optString("type").equals("photo")) {
                    b = PhotoRenderer.load(p.file(p.data.getString("source")), 200);
                } else {
                    MediaMetadataRetriever r = new MediaMetadataRetriever();
                    try {
                        r.setDataSource(p.file(p.data.getJSONArray("clips").getJSONObject(0).getString("file")).getPath());
                        b = r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 200, 200);
                    } finally { r.release(); }
                }
            } catch (Exception ignored) { }
            Bitmap done = b;
            runOnUiThread(() -> img.setImageBitmap(done));
        }).start();
    }

    private void menu(Project p) {
        new AlertDialog.Builder(this).setItems(new String[]{"Rename", "Delete"}, (d, w) -> {
            if (w == 0) Ui.ask(this, "Project name", p.data.optString("name"), s -> {
                if (s.isEmpty()) return;
                try { p.data.put("name", s); } catch (Exception ignored) { }
                p.save();
                refresh();
            });
            else new AlertDialog.Builder(this).setMessage("Delete this project?")
                    .setPositiveButton("Delete", (x, y) -> { p.delete(); refresh(); })
                    .setNegativeButton("Cancel", null).show();
        }).show();
    }
}
