package com.kayga.studio;

import android.graphics.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;

/** Turns the original photo plus the saved edit settings into pixels. Used for preview and export. */
final class PhotoRenderer {
    static final String[] FILTERS = {"Original", "Vivid", "Warm", "Cool", "B&W", "Sepia", "Fade", "Noir", "Teal"};
    static final String[] FRAMES = {"None", "White", "Black", "Neon", "Rounded"};

    static Bitmap load(File f, int maxSide) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, info, src) -> {
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            d.setMutableRequired(true);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            float k = Math.min(1f, (float) maxSide / Math.max(w, h));
            d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
        });
    }

    /** Rotation and mirroring, then the crop rectangle (stored as fractions 0..1). */
    static Bitmap geometry(Bitmap src, JSONObject s, boolean crop) {
        Matrix m = new Matrix();
        if (s.optBoolean("flip")) m.postScale(-1, 1);
        m.postRotate(s.optInt("rot") * 90);
        Bitmap b = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true);
        JSONArray c = s.optJSONArray("crop");
        if (!crop || c == null) return b;
        int x = (int) (c.optDouble(0) * b.getWidth()), y = (int) (c.optDouble(1) * b.getHeight());
        int w = (int) ((c.optDouble(2) - c.optDouble(0)) * b.getWidth());
        int h = (int) ((c.optDouble(3) - c.optDouble(1)) * b.getHeight());
        x = Math.max(0, Math.min(x, b.getWidth() - 1));
        y = Math.max(0, Math.min(y, b.getHeight() - 1));
        w = Math.max(1, Math.min(w, b.getWidth() - x));
        h = Math.max(1, Math.min(h, b.getHeight() - y));
        return Bitmap.createBitmap(b, x, y, w, h);
    }

    static ColorMatrix colors(JSONObject s) {
        ColorMatrix m = new ColorMatrix();
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(1 + s.optInt("saturation") / 100f);
        m.postConcat(sat);
        float e = (float) Math.pow(2, s.optInt("exposure") / 100.0);
        float c = 1 + s.optInt("contrast") / 100f;
        float o = 128 * (1 - c) + s.optInt("brightness");
        float t = s.optInt("temperature") * 0.4f;
        m.postConcat(new ColorMatrix(new float[]{
                e * c, 0, 0, 0, o + t,
                0, e * c, 0, 0, o,
                0, 0, e * c, 0, o - t,
                0, 0, 0, 1, 0}));
        m.postConcat(filter(s.optInt("filter")));
        return m;
    }

    private static ColorMatrix filter(int i) {
        ColorMatrix m = new ColorMatrix();
        switch (i) {
            case 1: m.setSaturation(1.4f); break;
            case 2: m.set(new float[]{1.08f,0,0,0,10, 0,1.02f,0,0,4, 0,0,0.9f,0,0, 0,0,0,1,0}); break;
            case 3: m.set(new float[]{0.9f,0,0,0,0, 0,1,0,0,2, 0,0,1.12f,0,12, 0,0,0,1,0}); break;
            case 4: m.setSaturation(0); break;
            case 5: m.setSaturation(0);
                m.postConcat(new ColorMatrix(new float[]{1.1f,0,0,0,18, 0,0.98f,0,0,6, 0,0,0.8f,0,0, 0,0,0,1,0})); break;
            case 6: m.set(new float[]{0.85f,0,0,0,32, 0,0.85f,0,0,32, 0,0,0.85f,0,36, 0,0,0,1,0}); break;
            case 7: m.setSaturation(0);
                m.postConcat(new ColorMatrix(new float[]{1.4f,0,0,0,-55, 0,1.4f,0,0,-55, 0,0,1.4f,0,-55, 0,0,0,1,0})); break;
            case 8: m.set(new float[]{1.1f,0,0,0,0, 0,1,0,0,4, -0.1f,0.15f,0.95f,0,8, 0,0,0,1,0}); break;
            default: break;
        }
        return m;
    }

    /** Everything except text, stickers, drawing and frame. */
    static Bitmap base(Bitmap src, JSONObject s, boolean crop) {
        Bitmap g = geometry(src, s, crop);
        Bitmap out = Bitmap.createBitmap(g.getWidth(), g.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(colors(s)));
        new Canvas(out).drawBitmap(g, 0, 0, p);
        int sharp = s.optInt("sharpness");
        if (sharp > 0) sharpen(out, sharp / 100f);
        int blur = s.optInt("blur"), bg = s.optInt("focus");
        if (blur > 0) out = blur(out, blur);
        if (bg > 0) out = focusBlur(out, bg);
        return out;
    }

    private static Bitmap blur(Bitmap b, int amount) {
        float k = 1 + amount / 100f * Math.max(b.getWidth(), b.getHeight()) / 80f;
        Bitmap small = Bitmap.createScaledBitmap(b, Math.max(1, (int) (b.getWidth() / k)),
                Math.max(1, (int) (b.getHeight() / k)), true);
        return Bitmap.createScaledBitmap(small, b.getWidth(), b.getHeight(), true);
    }

    /** Blurs the edges and keeps the centre sharp. */
    private static Bitmap focusBlur(Bitmap sharp, int amount) {
        Bitmap out = blur(sharp, amount);
        if (out == sharp) return sharp;
        out = out.copy(Bitmap.Config.ARGB_8888, true);
        int w = out.getWidth(), h = out.getHeight();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        BitmapShader bs = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        RadialGradient mask = new RadialGradient(w / 2f, h / 2f, Math.max(w, h) * 0.5f,
                new int[]{0xFF000000, 0xFF000000, 0}, new float[]{0, 0.45f, 0.85f}, Shader.TileMode.CLAMP);
        p.setShader(new ComposeShader(bs, mask, PorterDuff.Mode.DST_IN));
        new Canvas(out).drawRect(0, 0, w, h, p);
        return out;
    }

    private static void sharpen(Bitmap b, float a) {
        int w = b.getWidth(), h = b.getHeight();
        if (w < 3 || h < 3) return;
        int[] prev = new int[w], cur = new int[w], next = new int[w], out = new int[w];
        b.getPixels(prev, 0, w, 0, 0, w, 1);
        b.getPixels(cur, 0, w, 0, 1, w, 1);
        for (int y = 1; y < h - 1; y++) {
            b.getPixels(next, 0, w, 0, y + 1, w, 1);
            out[0] = cur[0];
            out[w - 1] = cur[w - 1];
            for (int x = 1; x < w - 1; x++) {
                int c = cur[x], v = c & 0xFF000000;
                for (int sh = 0; sh <= 16; sh += 8) {
                    int m = (c >> sh) & 255;
                    int n = ((prev[x] >> sh) & 255) + ((next[x] >> sh) & 255)
                            + ((cur[x - 1] >> sh) & 255) + ((cur[x + 1] >> sh) & 255);
                    int r = (int) (m + a * (4 * m - n));
                    v |= Math.max(0, Math.min(255, r)) << sh;
                }
                out[x] = v;
            }
            b.setPixels(out, 0, w, 0, y, w, 1);
            int[] t = prev; prev = cur; cur = next; next = t;
        }
    }

    /** Draws strokes, text, stickers and the frame into the rectangle r. */
    static void decorate(Canvas c, RectF r, JSONObject s) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        JSONArray strokes = s.optJSONArray("strokes");
        c.save();
        c.clipRect(r);
        if (strokes != null) for (int i = 0; i < strokes.length(); i++) {
            JSONObject k = strokes.optJSONObject(i);
            JSONArray pts = k.optJSONArray("p");
            Path path = new Path();
            for (int j = 0; j + 1 < pts.length(); j += 2) {
                float x = r.left + (float) pts.optDouble(j) * r.width();
                float y = r.top + (float) pts.optDouble(j + 1) * r.height();
                if (j == 0) { path.moveTo(x, y); path.lineTo(x + 0.1f, y); } else path.lineTo(x, y);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeWidth((float) k.optDouble("w") * r.width());
            p.setColor(k.optInt("c"));
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        JSONArray items = s.optJSONArray("items");
        String[] fonts = {"sans-serif-black", "serif", "monospace", "cursive"};
        if (items != null) for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            p.setColor(it.optInt("color", Color.WHITE));
            p.setTextSize((float) it.optDouble("size", 0.1) * r.width());
            p.setTypeface(Typeface.create(fonts[it.optInt("font") % fonts.length], Typeface.NORMAL));
            p.setShadowLayer(p.getTextSize() / 14, 0, 0, 0xAA000000);
            c.drawText(it.optString("text"), r.left + (float) it.optDouble("x") * r.width(),
                    r.top + (float) it.optDouble("y") * r.height(), p);
        }
        p.clearShadowLayer();
        int frame = s.optInt("frame");
        if (frame > 0) {
            float t = Math.min(r.width(), r.height()) * 0.04f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(t * 2);
            if (frame == 1) p.setColor(Color.WHITE);
            if (frame == 2) p.setColor(Color.BLACK);
            if (frame == 3) p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                    Ui.PURPLE, 0xFF22D3EE, Shader.TileMode.CLAMP));
            if (frame == 4) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.BLACK);
                Path corners = new Path();
                corners.setFillType(Path.FillType.EVEN_ODD);
                corners.addRect(r, Path.Direction.CW);
                corners.addRoundRect(r, t * 3, t * 3, Path.Direction.CW);
                c.drawPath(corners, p);
            } else c.drawRect(r, p);
        }
        c.restore();
    }

    static Bitmap export(File source, JSONObject s) throws IOException {
        Bitmap b = base(load(source, 4096), s, true);
        decorate(new Canvas(b), new RectF(0, 0, b.getWidth(), b.getHeight()), s);
        int pct = s.optInt("resize", 100);
        if (pct == 100) return b;
        return Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * pct / 100),
                Math.max(1, b.getHeight() * pct / 100), true);
    }
}
