package com.block.song;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * ONLINE MUSIC only. Does not modify the local Music Playlist or Meme Soundboard.
 * Stores direct MP3 URLs in SharedPreferences and controls OnlineMp3 playback.
 */
public final class OnlineMusicPanel {
    private static final int BG = Color.rgb(24, 22, 31);
    private static final int PURPLE = Color.rgb(164, 92, 255);
    private static final int WHITE = Color.WHITE;
    private static final int MUTED = Color.rgb(184, 177, 198);
    private static final String PREFS = "block_song_online_music";
    private static final String LINKS = "saved_links";

    private OnlineMusicPanel() {}

    public static void attach(final Activity activity, LinearLayout root) {
        final SharedPreferences prefs =
                activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);

        final LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(activity, 14), dp(activity, 14),
                dp(activity, 14), dp(activity, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        bg.setCornerRadius(dp(activity, 16));
        bg.setStroke(dp(activity, 1), PURPLE);
        card.setBackground(bg);

        TextView title = new TextView(activity);
        title.setText("ONLINE MUSIC");
        title.setTextColor(WHITE);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView subtitle = new TextView(activity);
        subtitle.setText("Simpan beberapa link MP3 dan putar langsung dari daftar.");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(11);
        LinearLayout.LayoutParams subLp =
                new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(activity, 4);
        card.addView(subtitle, subLp);

        final EditText urlInput = new EditText(activity);
        urlInput.setSingleLine(true);
        urlInput.setTextSize(13);
        urlInput.setTextColor(WHITE);
        urlInput.setHintTextColor(MUTED);
        urlInput.setHint("Tempel link MP3 HTTP/HTTPS");
        urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.rgb(39, 36, 49));
        inputBg.setCornerRadius(dp(activity, 10));
        inputBg.setStroke(dp(activity, 1), Color.rgb(91, 75, 116));
        urlInput.setBackground(inputBg);
        urlInput.setPadding(dp(activity, 10), 0, dp(activity, 10), 0);
        LinearLayout.LayoutParams inputLp =
                new LinearLayout.LayoutParams(-1, dp(activity, 48));
        inputLp.topMargin = dp(activity, 12);
        card.addView(urlInput, inputLp);

        final TextView status = new TextView(activity);
        status.setText("Siap. Aktifkan koneksi Shizuku sebelum memutar.");
        status.setTextColor(MUTED);
        status.setTextSize(11);
        LinearLayout.LayoutParams statusLp =
                new LinearLayout.LayoutParams(-1, -2);
        statusLp.topMargin = dp(activity, 9);
        card.addView(status, statusLp);

        LinearLayout actionRow = new LinearLayout(activity);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionLp =
                new LinearLayout.LayoutParams(-1, -2);
        actionLp.topMargin = dp(activity, 9);
        card.addView(actionRow, actionLp);

        Button save = makeButton(activity, "SIMPAN LINK", PURPLE);
        Button play = makeButton(activity, "PUTAR LINK", Color.rgb(91, 64, 130));
        addWeighted(actionRow, save, activity, 6, 3);
        addWeighted(actionRow, play, activity, 3, 6);

        LinearLayout transport = new LinearLayout(activity);
        transport.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams transportLp =
                new LinearLayout.LayoutParams(-1, -2);
        transportLp.topMargin = dp(activity, 7);
        card.addView(transport, transportLp);

        final Button pauseResume =
                makeButton(activity, "Ⅱ JEDA", Color.rgb(91, 64, 130));
        Button stop = makeButton(activity, "■ STOP", Color.rgb(75, 66, 91));
        addWeighted(transport, pauseResume, activity, 6, 3);
        addWeighted(transport, stop, activity, 3, 6);

        TextView listTitle = new TextView(activity);
        listTitle.setText("LINK TERSIMPAN");
        listTitle.setTextColor(PURPLE);
        listTitle.setTextSize(12);
        listTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        LinearLayout.LayoutParams listTitleLp =
                new LinearLayout.LayoutParams(-1, -2);
        listTitleLp.topMargin = dp(activity, 13);
        card.addView(listTitle, listTitleLp);

        final LinearLayout savedList = new LinearLayout(activity);
        savedList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams listLp =
                new LinearLayout.LayoutParams(-1, -2);
        listLp.topMargin = dp(activity, 5);
        card.addView(savedList, listLp);

        final Handler main = new Handler(Looper.getMainLooper());
        OnlineMp3.setStatusListener(new OnlineMp3.StatusListener() {
            @Override
            public void onStatus(final String message) {
                main.post(new Runnable() {
                    @Override public void run() {
                        status.setText(message);
                        pauseResume.setText(
                                OnlineMp3.isPaused() ? "▶ LANJUTKAN" : "Ⅱ JEDA");
                    }
                });
            }
        });

        final Runnable[] refreshList = new Runnable[1];
        refreshList[0] = new Runnable() {
            @Override public void run() {
                savedList.removeAllViews();
                ArrayList<String> links = readLinks(prefs);
                if (links.isEmpty()) {
                    TextView empty = new TextView(activity);
                    empty.setText("Belum ada link tersimpan.");
                    empty.setTextColor(MUTED);
                    empty.setTextSize(11);
                    savedList.addView(empty);
                    return;
                }

                for (final String link : links) {
                    LinearLayout row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(activity, 7), dp(activity, 5),
                            dp(activity, 7), dp(activity, 5));
                    GradientDrawable rowBg = new GradientDrawable();
                    rowBg.setColor(Color.rgb(39, 36, 49));
                    rowBg.setCornerRadius(dp(activity, 9));
                    row.setBackground(rowBg);

                    TextView label = new TextView(activity);
                    label.setText(shortLink(link));
                    label.setTextColor(WHITE);
                    label.setTextSize(10);
                    label.setSingleLine(true);
                    label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));

                    Button itemPlay = makeButton(activity, "PUTAR", PURPLE);
                    itemPlay.setTextSize(10);
                    row.addView(itemPlay, new LinearLayout.LayoutParams(
                            dp(activity, 68), dp(activity, 36)));

                    Button delete = makeButton(activity, "HAPUS", Color.rgb(105, 48, 62));
                    delete.setTextSize(10);
                    LinearLayout.LayoutParams deleteLp =
                            new LinearLayout.LayoutParams(dp(activity, 68), dp(activity, 36));
                    deleteLp.leftMargin = dp(activity, 5);
                    row.addView(delete, deleteLp);

                    itemPlay.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            startUrl(activity, link, status);
                            pauseResume.setText("Ⅱ JEDA");
                        }
                    });

                    delete.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            HashSet<String> updated = new HashSet<String>(prefs.getStringSet(
                                    LINKS, new HashSet<String>()));
                            updated.remove(link);
                            prefs.edit().putStringSet(LINKS, updated).apply();
                            refreshList[0].run();
                            Toast.makeText(activity, "Link dihapus.", Toast.LENGTH_SHORT).show();
                        }
                    });

                    LinearLayout.LayoutParams rowLp =
                            new LinearLayout.LayoutParams(-1, -2);
                    rowLp.bottomMargin = dp(activity, 5);
                    savedList.addView(row, rowLp);
                }
            }
        };

        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String link = urlInput.getText().toString().trim();
                if (!isHttpUrl(link)) {
                    status.setText("Masukkan link audio HTTP/HTTPS langsung.");
                    return;
                }
                HashSet<String> updated = new HashSet<String>(
                        prefs.getStringSet(LINKS, new HashSet<String>()));
                if (updated.contains(link)) {
                    status.setText("Link sudah tersimpan.");
                    return;
                }
                updated.add(link);
                prefs.edit().putStringSet(LINKS, updated).apply();
                urlInput.setText("");
                status.setText("Link berhasil disimpan.");
                refreshList[0].run();
            }
        });

        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String link = urlInput.getText().toString().trim();
                if (!isHttpUrl(link)) {
                    status.setText("Masukkan link MP3 atau pilih link tersimpan.");
                    return;
                }
                startUrl(activity, link, status);
                pauseResume.setText("Ⅱ JEDA");
            }
        });

        pauseResume.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (OnlineMp3.isPaused()) {
                    OnlineMp3.resume();
                    pauseResume.setText("Ⅱ JEDA");
                } else {
                    OnlineMp3.pause();
                    pauseResume.setText("▶ LANJUTKAN");
                }
            }
        });

        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                OnlineMp3.stop();
                pauseResume.setText("Ⅱ JEDA");
                status.setText("Online Music dihentikan.");
            }
        });

        refreshList[0].run();

        LinearLayout.LayoutParams cardLp =
                new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(activity, 14);
        root.addView(card, cardLp);
    }

    private static void startUrl(Activity activity, String url, TextView status) {
        if (!isHttpUrl(url)) {
            status.setText("Link tidak valid.");
            return;
        }
        try {
            IBinder binder = getEngineBinder();
            if (binder == null || !binder.pingBinder() || !isEngineLive()) {
                status.setText("Koneksi belum aktif. Aktifkan Shizuku dan KONEKSI GAME dahulu.");
                return;
            }
            String id = "online-" + UUID.randomUUID().toString();
            OnlineMp3.play(url, id, binder);
            status.setText("Menghubungkan ke link audio...");
        } catch (Exception e) {
            status.setText("Gagal memulai: " + String.valueOf(e.getMessage()));
        }
    }

    private static boolean isHttpUrl(String url) {
        return url != null && (url.startsWith("http://") || url.startsWith("https://"));
    }

    private static ArrayList<String> readLinks(SharedPreferences prefs) {
        Set<String> stored = prefs.getStringSet(LINKS, new HashSet<String>());
        ArrayList<String> links = new ArrayList<String>(stored);
        Collections.sort(links);
        return links;
    }

    private static String shortLink(String link) {
        if (link.length() <= 54) return link;
        return link.substring(0, 25) + "…" + link.substring(link.length() - 24);
    }

    private static void addWeighted(LinearLayout row, Button button,
                                    Activity activity, int rightMargin, int leftMargin) {
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, dp(activity, 44), 1);
        lp.rightMargin = dp(activity, rightMargin);
        lp.leftMargin = dp(activity, leftMargin);
        row.addView(button, lp);
    }

    private static IBinder getEngineBinder() throws Exception {
        return Engine.INSTANCE.binderForOnline();
    }

    private static boolean isEngineLive() throws Exception {
        Class<?> engine = Class.forName("com.block.song.Engine");
        Field instanceField = engine.getField("INSTANCE");
        Object instance = instanceField.get(null);
        Method getLive = engine.getMethod("getLive");
        Object result = getLive.invoke(instance);
        return Boolean.TRUE.equals(result);
    }

    private static Button makeButton(Activity activity, String text, int color) {
        Button button = new Button(activity);
        button.setText(text);
        button.setTextColor(WHITE);
        button.setTextSize(12);
        button.setAllCaps(false);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(activity, 10));
        button.setBackground(shape);
        return button;
    }

    private static int dp(Activity activity, int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }
}
