package com.kayga.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

final class Ui {
    static final int PURPLE = 0xFF8B5CF6, BLUE = 0xFF2563EB;

    static boolean dark(Context c) { return c.getSharedPreferences("ui", 0).getBoolean("dark", true); }
    static int bg(Context c) { return dark(c) ? 0xFF0B0B10 : 0xFFF4F4F8; }
    static int card(Context c) { return dark(c) ? 0xFF1A1A23 : 0xFFFFFFFF; }
    static int fg(Context c) { return dark(c) ? 0xFFF5F5FA : 0xFF15151C; }
    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static void bars(Activity a) {
        a.getWindow().setStatusBarColor(bg(a));
        a.getWindow().setNavigationBarColor(bg(a));
        a.getWindow().getDecorView().setSystemUiVisibility(dark(a) ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }

    static GradientDrawable round(Context c, int... colors) {
        GradientDrawable g = colors.length > 1
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors) : new GradientDrawable();
        if (colors.length == 1) g.setColor(colors[0]);
        g.setCornerRadius(dp(c, 16));
        return g;
    }

    static TextView text(Context c, String s, int sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(fg(c));
        t.setPadding(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
        return t;
    }

    static TextView button(Context c, String s, boolean primary, Runnable r) {
        TextView t = text(c, s, 14);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 11), dp(c, 16), dp(c, 11));
        t.setBackground(primary ? round(c, PURPLE, BLUE) : round(c, card(c)));
        if (primary) t.setTextColor(Color.WHITE);
        t.setOnClickListener(v -> {
            v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(60)
                    .withEndAction(() -> v.animate().scaleX(1).scaleY(1).setDuration(90));
            r.run();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
        t.setLayoutParams(p);
        return t;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static HorizontalScrollView scroll(Context c, View child) {
        HorizontalScrollView h = new HorizontalScrollView(c);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(child);
        return h;
    }

    static View slider(Context c, String label, int min, int max, int value, IntConsumer onDone) {
        LinearLayout l = row(c);
        TextView t = text(c, label + "  " + value, 13);
        l.addView(t, new LinearLayout.LayoutParams(dp(c, 130), -2));
        SeekBar s = new SeekBar(c);
        s.setMax(max - min);
        s.setProgress(value - min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int p, boolean user) { t.setText(label + "  " + (p + min)); }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) { onDone.accept(b.getProgress() + min); }
        });
        l.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
        return l;
    }

    static void ask(Activity a, String title, String initial, Consumer<String> ok) {
        EditText e = new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setText(initial);
        new AlertDialog.Builder(a).setTitle(title).setView(e)
                .setPositiveButton("OK", (d, w) -> ok.accept(e.getText().toString().trim()))
                .setNegativeButton("Cancel", null).show();
    }

    static void toast(Context c, String s) { Toast.makeText(c, s, Toast.LENGTH_LONG).show(); }
}
