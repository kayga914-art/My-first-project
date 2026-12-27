package com.kayga.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PhotoActivity extends Activity {
    private static final int[] COLORS = {-1, 0xFF000000, 0xFF8B5CF6, 0xFF22D3EE, 0xFFEF4444, 0xFFFACC15, 0xFF22C55E};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<String> undo = new ArrayList<>();
    private Project project;
    private JSONObject s;
    private Bitmap source, shown, original;
    private Canvas2 view;
    private LinearLayout panel;
    private String tool = "Adjust";
    private int color = -1, brush = 12, generation;
    private boolean comparing;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.bars(this);
        try {
            project = Project.load(new File(Project.root(this), getIntent().getStringExtra("dir")));
            s = project.data.optJSONObject("edit");
            if (s == null) s = new JSONObject();
            source = PhotoRenderer.load(project.file(project.data.getString("source")), 1280);
        } catch (Exception e) {
            Ui.toast(this, "Cannot open photo: " + e.getMessage());
            finish();
            return;
        }
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.button(this, "←", false, this::finish));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        top.addView(Ui.button(this, "↶ Undo", false, this::undo));
        TextView compare = Ui.button(this, "Hold: Before", false, () -> {});
        compare.setOnTouchListener((v, e) -> {
            comparing = e.getAction() != MotionEvent.ACTION_UP && e.getAction() != MotionEvent.ACTION_CANCEL;
            view.invalidate();
            return true;
        });
        top.addView(compare);
        top.addView(Ui.button(this, "Export", true, this::exportDialog));
        root.addView(top);
        view = new Canvas2(this);
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));
        panel = Ui.column(this);
        ScrollView sv = new ScrollView(this);
        sv.addView(panel);
        root.addView(sv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 190)));
        LinearLayout tabs = Ui.row(this);
        for (String t : new String[]{"Adjust", "Filters", "Crop", "Text", "Stickers", "Draw", "Frame"})
            tabs.addView(Ui.button(this, t, false, () -> { tool = t; showPanel(); render(); }));
        root.addView(Ui.scroll(this, tabs));
        setContentView(root);
        showPanel();
        render();
    }

    private void remember() {
        undo.add(s.toString());
        if (undo.size() > 40) undo.remove(0);
    }

    private void changed() {
        try { project.data.put("edit", s); } catch (JSONException ignored) { }
        project.save();
        render();
    }

    private void set(String key, Object value) {
        remember();
        try { s.put(key, value); } catch (JSONException ignored) { }
        changed();
    }

    private void undo() {
        if (undo.isEmpty()) { Ui.toast(this, "Nothing to undo"); return; }
        try { s = new JSONObject(undo.remove(undo.size() - 1)); } catch (JSONException ignored) { }
        changed();
        showPanel();
    }

    private void render() {
        int mine = ++generation;
        String state = s.toString();
        boolean crop = !tool.equals("Crop");
        worker.execute(() -> {
            if (mine != generation) return;
            try {
                JSONObject o = new JSONObject(state);
                Bitmap after = PhotoRenderer.base(source, o, crop);
                Bitmap before = PhotoRenderer.geometry(source, o, crop);
                runOnUiThread(() -> {
                    if (mine != generation) return;
                    shown = after;
                    original = before;
                    view.invalidate();
                });
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(() -> Ui.toast(this, "Edit failed: " + e.getMessage()));
            }
        });
        view.invalidate();
    }

    private void slider(String label, String key, int min, int max, int def) {
        panel.addView(Ui.slider(this, label, min, max, s.optInt(key, def), v -> set(key, v)));
    }

    private LinearLayout chips() {
        LinearLayout l = Ui.row(this);
        panel.addView(Ui.scroll(this, l));
        return l;
    }

    private void colorChips() {
        LinearLayout l = chips();
        for (int c : COLORS) {
            TextView t = Ui.button(this, "●", false, () -> color = c);
            t.setTextColor(c);
            t.setTextSize(24);
            l.addView(t);
        }
    }

    private void showPanel() {
        panel.removeAllViews();
        switch (tool) {
            case "Adjust":
                slider("Brightness", "brightness", -100, 100, 0);
                slider("Contrast", "contrast", -80, 100, 0);
                slider("Exposure", "exposure", -100, 100, 0);
                slider("Saturation", "saturation", -100, 100, 0);
                slider("Temperature", "temperature", -100, 100, 0);
                slider("Sharpness", "sharpness", 0, 100, 0);
                slider("Blur", "blur", 0, 100, 0);
                slider("Edge blur", "focus", 0, 100, 0);
                break;
            case "Filters": {
                LinearLayout l = chips();
                for (int i = 0; i < PhotoRenderer.FILTERS.length; i++) {
                    int n = i;
                    l.addView(Ui.button(this, PhotoRenderer.FILTERS[i], false, () -> set("filter", n)));
                }
                break;
            }
            case "Crop": {
                panel.addView(Ui.text(this, "Drag on the photo to select an area, or pick a shape:", 13));
                LinearLayout l = chips();
                l.addView(Ui.button(this, "Full", false, () -> { remember(); s.remove("crop"); changed(); }));
                int[][] shapes = {{1, 1}, {4, 5}, {16, 9}, {9, 16}};
                for (int[] a : shapes) l.addView(Ui.button(this, a[0] + ":" + a[1], false, () -> ratio(a[0], a[1])));
                LinearLayout r = chips();
                r.addView(Ui.button(this, "Rotate ⟳", false, () -> { s.remove("crop"); set("rot", (s.optInt("rot") + 1) % 4); }));
                r.addView(Ui.button(this, "Mirror ⇋", false, () -> { s.remove("crop"); set("flip", !s.optBoolean("flip")); }));
                slider("Resize %", "resize", 10, 100, 100);
                break;
            }
            case "Text":
                colorChips();
                LinearLayout fonts = chips();
                String[] names = {"Bold", "Serif", "Mono", "Script"};
                for (int i = 0; i < names.length; i++) {
                    int f = i;
                    fonts.addView(Ui.button(this, "+ " + names[i], i == 0,
                            () -> Ui.ask(this, "Your text", "", t -> addItem(t, f, 0.1))));
                }
                itemControls();
                break;
            case "Stickers": {
                LinearLayout l = chips();
                for (String e : new String[]{"😀", "😂", "😍", "😎", "🔥", "❤️", "⭐", "🎉", "👑", "✨", "💯", "📸"})
                    l.addView(Ui.button(this, e, false, () -> addItem(e, 0, 0.18)));
                itemControls();
                break;
            }
            case "Draw":
                panel.addView(Ui.text(this, "Draw on the photo with your finger", 13));
                colorChips();
                panel.addView(Ui.slider(this, "Brush", 2, 60, brush, v -> brush = v));
                LinearLayout d = chips();
                d.addView(Ui.button(this, "Clear drawing", false, () -> set("strokes", new JSONArray())));
                break;
            default: {
                LinearLayout l = chips();
                for (int i = 0; i < PhotoRenderer.FRAMES.length; i++) {
                    int n = i;
                    l.addView(Ui.button(this, PhotoRenderer.FRAMES[i], false, () -> set("frame", n)));
                }
            }
        }
    }

    private void itemControls() {
        panel.addView(Ui.text(this, "Drag text and stickers on the photo to move them", 13));
        LinearLayout l = chips();
        l.addView(Ui.button(this, "Bigger", false, () -> scaleLast(1.2)));
        l.addView(Ui.button(this, "Smaller", false, () -> scaleLast(1 / 1.2)));
        l.addView(Ui.button(this, "Delete last", false, () -> {
            JSONArray a = s.optJSONArray("items");
            if (a == null || a.length() == 0) return;
            remember();
            a.remove(view.last >= 0 && view.last < a.length() ? view.last : a.length() - 1);
            view.last = -1;
            changed();
        }));
    }

    private void addItem(String text, int font, double size) {
        if (text.isEmpty()) return;
        remember();
        try {
            JSONArray a = s.optJSONArray("items");
            if (a == null) s.put("items", a = new JSONArray());
            a.put(new JSONObject().put("text", text).put("font", font).put("color", color)
                    .put("size", size).put("x", 0.5).put("y", 0.5));
            view.last = a.length() - 1;
        } catch (JSONException ignored) { }
        changed();
    }

    private void scaleLast(double k) {
        JSONArray a = s.optJSONArray("items");
        if (a == null || a.length() == 0) return;
        remember();
        int i = view.last >= 0 && view.last < a.length() ? view.last : a.length() - 1;
        JSONObject o = a.optJSONObject(i);
        try { o.put("size", o.optDouble("size") * k); } catch (JSONException ignored) { }
        changed();
    }

    private void crop(double l, double t, double r, double b) {
        try { set("crop", new JSONArray().put(l).put(t).put(r).put(b)); } catch (JSONException ignored) { }
    }

    private void ratio(int rw, int rh) {
        boolean turned = s.optInt("rot") % 2 == 1;
        double w = turned ? source.getHeight() : source.getWidth(), h = turned ? source.getWidth() : source.getHeight();
        double want = (double) rw / rh, have = w / h;
        double cw = want < have ? want / have : 1, ch = want < have ? 1 : have / want;
        crop((1 - cw) / 2, (1 - ch) / 2, (1 + cw) / 2, (1 + ch) / 2);
    }

    private void exportDialog() {
        String[] types = {"JPG (high)", "JPG (small)", "PNG", "WebP"};
        new AlertDialog.Builder(this).setTitle("Export as").setItems(types, (d, w) -> {
            Ui.toast(this, "Saving…");
            String state = s.toString();
            worker.execute(() -> {
                try {
                    Bitmap b = PhotoRenderer.export(project.file(project.data.getString("source")), new JSONObject(state));
                    String ext = w < 2 ? "jpg" : w == 2 ? "png" : "webp";
                    String mime = w < 2 ? "image/jpeg" : "image/" + ext;
                    Bitmap.CompressFormat f = w < 2 ? Bitmap.CompressFormat.JPEG
                            : w == 2 ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.WEBP_LOSSY;
                    Uri uri = Gallery.save(this, mime, "KAYGA_" + System.currentTimeMillis() + "." + ext,
                            out -> b.compress(f, w == 1 ? 75 : 95, out));
                    runOnUiThread(() -> Gallery.savedDialog(this, uri, mime));
                } catch (Exception | OutOfMemoryError e) {
                    runOnUiThread(() -> Ui.toast(this, "Export failed: " + e.getMessage()));
                }
            });
        }).show();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }

    /** The photo, with touch handling for crop, drawing and moving items. */
    private final class Canvas2 extends View {
        private final RectF r = new RectF();
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private float sx, sy, ex, ey;
        private boolean cropping;
        private JSONObject stroke;
        int last = -1;
        private int drag = -1;

        Canvas2(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            Bitmap b = comparing ? original : shown;
            if (b == null) return;
            float k = Math.min((float) getWidth() / b.getWidth(), (float) getHeight() / b.getHeight());
            float w = b.getWidth() * k, h = b.getHeight() * k;
            r.set((getWidth() - w) / 2, (getHeight() - h) / 2, (getWidth() + w) / 2, (getHeight() + h) / 2);
            c.drawBitmap(b, null, r, paint);
            if (comparing) return;
            if (!tool.equals("Crop")) { PhotoRenderer.decorate(c, r, s); return; }
            Paint p = new Paint();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5);
            p.setColor(0xFF22D3EE);
            JSONArray cr = s.optJSONArray("crop");
            if (cropping) c.drawRect(Math.min(sx, ex), Math.min(sy, ey), Math.max(sx, ex), Math.max(sy, ey), p);
            else if (cr != null) c.drawRect(r.left + (float) cr.optDouble(0) * r.width(), r.top + (float) cr.optDouble(1) * r.height(),
                    r.left + (float) cr.optDouble(2) * r.width(), r.top + (float) cr.optDouble(3) * r.height(), p);
        }

        private double nx(float x) { return Math.max(0, Math.min(1, (x - r.left) / r.width())); }
        private double ny(float y) { return Math.max(0, Math.min(1, (y - r.top) / r.height())); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (r.isEmpty()) return false;
            int a = e.getActionMasked();
            float x = e.getX(), y = e.getY();
            getParent().requestDisallowInterceptTouchEvent(true);
            try {
                if (tool.equals("Crop")) {
                    if (a == MotionEvent.ACTION_DOWN) { sx = ex = x; sy = ey = y; cropping = true; }
                    ex = x; ey = y;
                    if (a == MotionEvent.ACTION_UP) {
                        cropping = false;
                        double l = nx(Math.min(sx, ex)), t = ny(Math.min(sy, ey)), rr = nx(Math.max(sx, ex)), bb = ny(Math.max(sy, ey));
                        if (rr - l > 0.05 && bb - t > 0.05) crop(l, t, rr, bb);
                    }
                } else if (tool.equals("Draw")) {
                    if (a == MotionEvent.ACTION_DOWN) {
                        remember();
                        JSONArray all = s.optJSONArray("strokes");
                        if (all == null) s.put("strokes", all = new JSONArray());
                        stroke = new JSONObject().put("c", color).put("w", brush / 1000.0).put("p", new JSONArray());
                        all.put(stroke);
                    }
                    if (stroke != null) stroke.getJSONArray("p").put(nx(x)).put(ny(y));
                    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { stroke = null; changed(); }
                } else {
                    JSONArray items = s.optJSONArray("items");
                    if (items == null) return true;
                    if (a == MotionEvent.ACTION_DOWN) {
                        double best = 0.2;
                        drag = -1;
                        for (int i = 0; i < items.length(); i++) {
                            JSONObject o = items.getJSONObject(i);
                            double d = Math.hypot(o.getDouble("x") - nx(x), o.getDouble("y") - ny(y));
                            if (d < best) { best = d; drag = i; }
                        }
                        if (drag >= 0) { remember(); last = drag; }
                    }
                    if (drag >= 0 && a == MotionEvent.ACTION_MOVE) items.getJSONObject(drag).put("x", nx(x)).put("y", ny(y));
                    if (drag >= 0 && (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)) { drag = -1; changed(); }
                }
            } catch (JSONException ignored) { }
            invalidate();
            return true;
        }
    }
}
