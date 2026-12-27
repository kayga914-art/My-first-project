package com.kayga.studio;

import android.content.Context;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.*;
import androidx.media3.transformer.*;
import com.google.common.collect.ImmutableList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Builds preview effects and the export composition from the saved project settings. */
@OptIn(markerClass = UnstableApi.class)
final class VideoExporter {
    static final String[] FILTERS = {"Original", "B&W", "Warm", "Cool", "Vivid", "Bright", "Contrast", "Invert"};
    static final String[] ASPECTS = {"9:16", "16:9", "1:1", "4:5"};

    static long duration(File f) throws IOException {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d == null) throw new IOException("Unsupported video");
            return Long.parseLong(d);
        } catch (RuntimeException e) {
            throw new IOException("Unsupported video file");
        } finally {
            r.release();
        }
    }

    static JSONObject newClip(File f) throws IOException, JSONException {
        long d = duration(f);
        return new JSONObject().put("file", f.getName()).put("duration", d).put("start", 0).put("end", d)
                .put("speed", 1.0).put("volume", 100).put("filter", 0).put("text", "");
    }

    /** Output size; "quality" is the length of the short side. */
    static int[] size(JSONObject project) {
        String[] a = project.optString("aspect", "9:16").split(":");
        double w = Double.parseDouble(a[0]), h = Double.parseDouble(a[1]);
        int q = project.optInt("quality", 720);
        int ow = w <= h ? q : (int) Math.round(q * w / h), oh = w <= h ? (int) Math.round(q * h / w) : q;
        return new int[]{ow / 2 * 2, oh / 2 * 2};
    }

    static List<Effect> effects(JSONObject project, JSONObject clip) {
        int[] s = size(project);
        List<Effect> fx = new ArrayList<>();
        fx.add(Presentation.createForWidthAndHeight(s[0], s[1], Presentation.LAYOUT_SCALE_TO_FIT));
        switch (clip.optInt("filter")) {
            case 1: fx.add(RgbFilter.createGrayscaleFilter()); break;
            case 2: fx.add(new RgbAdjustment.Builder().setRedScale(1.15f).setBlueScale(0.85f).build()); break;
            case 3: fx.add(new RgbAdjustment.Builder().setRedScale(0.85f).setBlueScale(1.18f).build()); break;
            case 4: fx.add(new HslAdjustment.Builder().adjustSaturation(35).build()); break;
            case 5: fx.add(new Brightness(0.12f)); break;
            case 6: fx.add(new Contrast(0.3f)); break;
            case 7: fx.add(RgbFilter.createInvertedFilter()); break;
            default: break;
        }
        String text = clip.optString("text");
        if (!text.isEmpty()) {
            SpannableString t = new SpannableString(" " + text + " ");
            int flags = Spanned.SPAN_INCLUSIVE_EXCLUSIVE, n = t.length();
            t.setSpan(new AbsoluteSizeSpan(Math.max(24, Math.min(s[0], s[1]) / 14)), 0, n, flags);
            t.setSpan(new ForegroundColorSpan(Color.WHITE), 0, n, flags);
            t.setSpan(new BackgroundColorSpan(0x99000000), 0, n, flags);
            OverlaySettings where = new OverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.7f).build();
            fx.add(new OverlayEffect(ImmutableList.of(TextOverlay.createStaticTextOverlay(t, where))));
        }
        return fx;
    }

    private static AudioProcessor volume(float v) {
        ChannelMixingAudioProcessor p = new ChannelMixingAudioProcessor();
        for (int ch = 1; ch <= 2; ch++) p.putChannelMixingMatrix(ChannelMixingMatrix.create(ch, ch).scaleBy(v));
        return p;
    }

    static Composition composition(File dir, JSONObject project, boolean audioOnly) throws JSONException {
        JSONArray clips = project.getJSONArray("clips");
        List<EditedMediaItem> items = new ArrayList<>();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.getJSONObject(i);
            MediaItem media = media(dir, c);
            List<AudioProcessor> audio = new ArrayList<>();
            List<Effect> video = new ArrayList<>(effects(project, c));
            int vol = c.optInt("volume", 100);
            if (vol != 100) audio.add(volume(vol / 100f));
            items.add(new EditedMediaItem.Builder(media).setRemoveVideo(audioOnly)
                    .setEffects(new Effects(audio, audioOnly ? new ArrayList<>() : video)).build());
        }
        EditedMediaItemSequence main = new EditedMediaItemSequence(items);
        String music = project.optString("music");
        Composition.Builder b;
        if (music.isEmpty()) {
            b = new Composition.Builder(main);
        } else {
            EditedMediaItem m = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(new File(dir, music))))
                    .setRemoveVideo(true)
                    .setEffects(new Effects(ImmutableList.of(volume(project.optInt("musicVolume", 60) / 100f)),
                            ImmutableList.of()))
                    .build();
            b = new Composition.Builder(main, new EditedMediaItemSequence(ImmutableList.of(m), true));
        }
        if (!audioOnly) b.experimentalSetForceAudioTrack(true);
        return b.build();
    }

    /**
     * An export in progress. Clips with a changed speed are first rendered one at a time, because the
     * speed effect only times frames correctly for a clip that starts at zero. Then all are joined.
     * Must be used on the main thread.
     */
    static final class Job {
        private final Context context;
        private final File dir, out;
        private final JSONObject project;
        private final boolean audioOnly;
        private final Transformer.Listener listener;
        private final List<File> temps = new ArrayList<>();
        private Transformer current;
        private int next, done, total = 1;
        private boolean cancelled;

        private Job(Context context, File dir, JSONObject project, boolean audioOnly, File out,
                    Transformer.Listener listener) throws JSONException {
            this.context = context;
            this.dir = dir;
            this.out = out;
            this.audioOnly = audioOnly;
            this.listener = listener;
            this.project = new JSONObject(project.toString());
            JSONArray clips = this.project.getJSONArray("clips");
            for (int i = 0; i < clips.length(); i++)
                if (clips.getJSONObject(i).optDouble("speed", 1) != 1) total++;
        }

        private Transformer build(Transformer.Listener l) {
            Transformer.Builder b = new Transformer.Builder(context)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC).addListener(l);
            if (!audioOnly) b.setVideoMimeType(MimeTypes.VIDEO_H264);
            return b.build();
        }

        private void step() throws JSONException, IOException {
            JSONArray clips = project.getJSONArray("clips");
            while (next < clips.length() && clips.getJSONObject(next).optDouble("speed", 1) == 1) next++;
            if (next == clips.length()) {
                current = build(new Transformer.Listener() {
                    @Override public void onCompleted(Composition c, ExportResult r) {
                        clean();
                        listener.onCompleted(c, r);
                    }
                    @Override public void onError(Composition c, ExportResult r, ExportException e) {
                        clean();
                        listener.onError(c, r, e);
                    }
                });
                current.start(composition(dir, project, audioOnly), out.getPath());
                return;
            }
            JSONObject clip = clips.getJSONObject(next);
            File temp = File.createTempFile("speed", ".mp4", context.getCacheDir());
            temps.add(temp);
            temp.delete();
            current = build(new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) {
                    if (cancelled) return;
                    try {
                        long d = duration(temp);
                        clip.put("file", temp.getAbsolutePath()).put("start", 0).put("end", d).put("speed", 1);
                        done++;
                        step();
                    } catch (Exception e) {
                        clean();
                        listener.onError(c, r, ExportException.createForUnexpected(e));
                    }
                }
                @Override public void onError(Composition c, ExportResult r, ExportException e) {
                    clean();
                    listener.onError(c, r, e);
                }
            });
            float speed = (float) clip.getDouble("speed");
            SonicAudioProcessor sonic = new SonicAudioProcessor();
            sonic.setSpeed(speed);
            sonic.setPitch(1f);
            EditedMediaItem item = new EditedMediaItem.Builder(media(dir, clip))
                    .setRemoveVideo(audioOnly)
                    .setEffects(new Effects(ImmutableList.of(sonic),
                            audioOnly ? ImmutableList.of() : ImmutableList.of(new SpeedChangeEffect(speed))))
                    .build();
            current.start(item, temp.getPath());
        }

        private void clean() {
            for (File f : temps) f.delete();
        }

        void cancel() {
            cancelled = true;
            if (current != null) current.cancel();
            clean();
        }

        /** Overall percentage, or -1 while unknown. */
        int progress() {
            ProgressHolder h = new ProgressHolder();
            if (current == null || current.getProgress(h) != Transformer.PROGRESS_STATE_AVAILABLE) return -1;
            return (done * 100 + h.progress) / total;
        }
    }

    private static MediaItem media(File dir, JSONObject c) throws JSONException {
        String name = c.getString("file");
        File f = name.startsWith("/") ? new File(name) : new File(dir, name);
        return new MediaItem.Builder()
                .setUri(Uri.fromFile(f))
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.getLong("start")).setEndPositionMs(c.getLong("end")).build())
                .build();
    }

    /** Must be called on the main thread. */
    static Job start(Context context, File dir, JSONObject project, boolean audioOnly, File out,
                     Transformer.Listener listener) throws JSONException, IOException {
        Job job = new Job(context, dir, project, audioOnly, out, listener);
        job.step();
        return job;
    }
}
