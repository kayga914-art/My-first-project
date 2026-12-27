package com.kayga.studio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.transformer.*;
import androidx.media3.ui.PlayerView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.nio.file.Files;

@OptIn(markerClass = UnstableApi.class)
public class VideoActivity extends Activity {
    private static final int ADD_CLIP = 1, ADD_MUSIC = 2;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Project project;
    private JSONObject data;
    private PlayerView playerView;
    private ExoPlayer player;
    private LinearLayout timeline, panel;
    private int selected;
    private String tool = "Trim";
    private Transformer transformer;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.bars(this);
        try {
            project = Project.load(new File(Project.root(this), getIntent().getStringExtra("dir")));
            data = project.data;
            data.getJSONArray("clips").getJSONObject(0);
        } catch (Exception e) {
            Ui.toast(this, "Cannot open video: " + e.getMessage());
            finish();
            return;
        }
        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.bg(this));
        LinearLayout top = Ui.row(this);
        top.addView(Ui.button(this, "←", false, this::finish));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        top.addView(Ui.button(this, "Export", true, this::exportDialog));
        root.addView(top);
        playerView = new PlayerView(this);
        root.addView(playerView, new LinearLayout.LayoutParams(-1, 0, 1));
        timeline = Ui.row(this);
        root.addView(Ui.scroll(this, timeline));
        panel = Ui.column(this);
        ScrollView sv = new ScrollView(this);
        sv.addView(panel);
        root.addView(sv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 170)));
        LinearLayout tabs = Ui.row(this);
        for (String t : new String[]{"Trim", "Speed", "Filters", "Text", "Audio", "Format"})
            tabs.addView(Ui.button(this, t, false, () -> { tool = t; showPanel(); }));
        root.addView(Ui.scroll(this, tabs));
        setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart();
        if (data != null) refresh();
    }

    @Override protected void onStop() {
        super.onStop();
        releasePlayer();
    }

    private JSONArray clips() { return data.optJSONArray("clips"); }
    private JSONObject clip() { return clips().optJSONObject(selected); }

    private void refresh() {
        selected = Math.max(0, Math.min(selected, clips().length() - 1));
        timeline.removeAllViews();
        for (int i = 0; i < clips().length(); i++) {
            int n = i;
            JSONObject c = clips().optJSONObject(i);
            double secs = (c.optLong("end") - c.optLong("start")) / 1000.0 / c.optDouble("speed", 1);
            timeline.addView(Ui.button(this, String.format("Clip %d\n%.1fs", i + 1, secs), i == selected,
                    () -> { selected = n; refresh(); }));
        }
        timeline.addView(Ui.button(this, "+ Add video", false, () -> pick("video/*", ADD_CLIP)));
        showPanel();
        preview();
    }

    private void releasePlayer() {
        if (player != null) player.release();
        player = null;
    }

    /** Plays the selected clip with its trim, speed, filter, text and aspect ratio. */
    private void preview() {
        releasePlayer();
        JSONObject c = clip();
        player = new ExoPlayer.Builder(this).build();
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException e) {
                Ui.toast(VideoActivity.this, "Preview error: " + e.getErrorCodeName());
            }
        });
        playerView.setPlayer(player);
        player.setVideoEffects(VideoExporter.effects(data, c));
        player.setMediaItem(new MediaItem.Builder()
                .setUri(Uri.fromFile(project.file(c.optString("file"))))
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.optLong("start")).setEndPositionMs(c.optLong("end")).build())
                .build());
        player.setPlaybackSpeed((float) c.optDouble("speed", 1));
        player.setVolume(Math.min(1f, c.optInt("volume", 100) / 100f));
        player.prepare();
    }

    private void set(JSONObject o, String key, Object value) {
        try { o.put(key, value); } catch (JSONException ignored) { }
        project.save();
        refresh();
    }

    private LinearLayout chips() {
        LinearLayout l = Ui.row(this);
        panel.addView(Ui.scroll(this, l));
        return l;
    }

    private void showPanel() {
        panel.removeAllViews();
        JSONObject c = clip();
        switch (tool) {
            case "Trim": {
                int len = (int) (c.optLong("duration") / 100);
                panel.addView(Ui.slider(this, "Start (0.1s)", 0, len, (int) (c.optLong("start") / 100), v -> {
                    if (v * 100L < c.optLong("end")) set(c, "start", v * 100L); else refresh();
                }));
                panel.addView(Ui.slider(this, "End (0.1s)", 0, len, (int) (c.optLong("end") / 100), v -> {
                    long end = v >= len ? c.optLong("duration") : v * 100L;
                    if (end > c.optLong("start")) set(c, "end", end); else refresh();
                }));
                LinearLayout l = chips();
                l.addView(Ui.button(this, "✂ Split here", false, this::split));
                l.addView(Ui.button(this, "◀ Move", false, () -> move(-1)));
                l.addView(Ui.button(this, "Move ▶", false, () -> move(1)));
                l.addView(Ui.button(this, "Delete clip", false, this::deleteClip));
                break;
            }
            case "Speed": {
                LinearLayout l = chips();
                for (double v : new double[]{0.25, 0.5, 1, 1.5, 2, 4})
                    l.addView(Ui.button(this, v + "x", c.optDouble("speed") == v, () -> set(c, "speed", v)));
                break;
            }
            case "Filters": {
                LinearLayout l = chips();
                for (int i = 0; i < VideoExporter.FILTERS.length; i++) {
                    int n = i;
                    l.addView(Ui.button(this, VideoExporter.FILTERS[i], c.optInt("filter") == i, () -> set(c, "filter", n)));
                }
                break;
            }
            case "Text": {
                LinearLayout l = chips();
                l.addView(Ui.button(this, "Write caption", true,
                        () -> Ui.ask(this, "Caption for this clip", c.optString("text"), t -> set(c, "text", t))));
                l.addView(Ui.button(this, "Remove", false, () -> set(c, "text", "")));
                break;
            }
            case "Audio": {
                panel.addView(Ui.slider(this, "Clip volume", 0, 100, c.optInt("volume", 100), v -> set(c, "volume", v)));
                LinearLayout l = chips();
                l.addView(Ui.button(this, data.optString("music").isEmpty() ? "+ Add music" : "Change music", true,
                        () -> pick("audio/*", ADD_MUSIC)));
                if (!data.optString("music").isEmpty()) {
                    l.addView(Ui.button(this, "Remove music", false, () -> set(data, "music", "")));
                    panel.addView(Ui.slider(this, "Music volume", 0, 100, data.optInt("musicVolume", 60),
                            v -> set(data, "musicVolume", v)));
                    panel.addView(Ui.text(this, "Music is heard in the exported video", 12));
                }
                l.addView(Ui.button(this, "Extract audio", false, () -> export(true)));
                break;
            }
            default: {
                LinearLayout l = chips();
                for (String a : VideoExporter.ASPECTS)
                    l.addView(Ui.button(this, a, data.optString("aspect", "9:16").equals(a), () -> set(data, "aspect", a)));
                LinearLayout q = chips();
                for (int v : new int[]{720, 1080, 2160})
                    q.addView(Ui.button(this, v == 2160 ? "4K" : v + "p", data.optInt("quality", 720) == v,
                            () -> set(data, "quality", v)));
            }
        }
    }

    private void split() {
        JSONObject c = clip();
        long at = c.optLong("start") + (player == null ? 0 : player.getCurrentPosition());
        if (at - c.optLong("start") < 200 || c.optLong("end") - at < 200) {
            Ui.toast(this, "Play to the point where you want to split, pause, then tap Split");
            return;
        }
        try {
            JSONObject second = new JSONObject(c.toString()).put("start", at);
            c.put("end", at);
            JSONArray out = new JSONArray();
            for (int i = 0; i < clips().length(); i++) {
                out.put(clips().get(i));
                if (i == selected) out.put(second);
            }
            set(data, "clips", out);
        } catch (JSONException e) { Ui.toast(this, "Split failed"); }
    }

    private void move(int by) {
        int to = selected + by;
        if (to < 0 || to >= clips().length()) return;
        try {
            Object a = clips().get(selected), b = clips().get(to);
            clips().put(selected, b);
            clips().put(to, a);
        } catch (JSONException ignored) { }
        selected = to;
        project.save();
        refresh();
    }

    private void deleteClip() {
        if (clips().length() == 1) { Ui.toast(this, "A project needs at least one clip"); return; }
        clips().remove(selected);
        project.save();
        refresh();
    }

    private void pick(String type, int code) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType(type), code);
        } catch (Exception e) { Ui.toast(this, "No file picker available"); }
    }

    @Override protected void onActivityResult(int code, int result, Intent intent) {
        if (result != RESULT_OK || intent == null || intent.getData() == null) return;
        Ui.toast(this, "Importing…");
        new Thread(() -> {
            try {
                String name = project.importMedia(this, intent.getData());
                JSONObject added = code == ADD_CLIP ? VideoExporter.newClip(project.file(name)) : null;
                main.post(() -> {
                    if (added != null) {
                        clips().put(added);
                        selected = clips().length() - 1;
                        project.save();
                        if (player != null) refresh();
                    } else {
                        set(data, "music", name);
                    }
                });
            } catch (Exception e) {
                main.post(() -> Ui.toast(this, "Import failed: " + e.getMessage()));
            }
        }).start();
    }

    private void exportDialog() {
        int[] s = VideoExporter.size(data);
        new AlertDialog.Builder(this).setTitle("Export MP4")
                .setMessage(s[0] + " × " + s[1] + "\nChange size in the Format tab.\nKeep the app open while exporting.")
                .setPositiveButton("Export", (d, w) -> export(false))
                .setNegativeButton("Cancel", null).show();
    }

    private void export(boolean audioOnly) {
        if (transformer != null) return;
        if (player != null) player.pause();
        releasePlayer();
        File out = new File(getCacheDir(), audioOnly ? "export.m4a" : "export.mp4");
        out.delete();
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Exporting…").setView(bar)
                .setCancelable(false).setNegativeButton("Cancel", null).create();
        dialog.show();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Runnable finished = () -> {
            transformer = null;
            dialog.dismiss();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            preview();
        };
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            if (transformer != null) transformer.cancel();
            finished.run();
        });
        try {
            transformer = VideoExporter.start(this, project.dir, data, audioOnly, out, new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) {
                    finished.run();
                    save(out, audioOnly ? "audio/mp4" : "video/mp4", audioOnly ? ".m4a" : ".mp4");
                }
                @Override public void onError(Composition c, ExportResult r, ExportException e) {
                    finished.run();
                    Ui.toast(VideoActivity.this, "Export failed: " + e.getErrorCodeName()
                            + ". Try a lower quality." + (audioOnly ? " The video may have no sound." : ""));
                }
            });
        } catch (Exception e) {
            finished.run();
            Ui.toast(this, "Export failed: " + e.getMessage());
            return;
        }
        main.post(new Runnable() {
            final ProgressHolder progress = new ProgressHolder();
            public void run() {
                if (transformer == null) return;
                if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE)
                    bar.setProgress(progress.progress);
                main.postDelayed(this, 500);
            }
        });
    }

    private void save(File file, String mime, String ext) {
        new Thread(() -> {
            try {
                Uri uri = Gallery.save(this, mime, "KAYGA_" + System.currentTimeMillis() + ext,
                        o -> Files.copy(file.toPath(), o));
                file.delete();
                main.post(() -> Gallery.savedDialog(this, uri, mime));
            } catch (Exception e) {
                main.post(() -> Ui.toast(this, "Saving failed: " + e.getMessage()));
            }
        }).start();
    }

    @Override protected void onDestroy() {
        if (transformer != null) transformer.cancel();
        transformer = null;
        super.onDestroy();
    }
}
