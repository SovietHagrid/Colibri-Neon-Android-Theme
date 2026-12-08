package com.republiquehagridienne.colibri;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.os.BatteryManager;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Widgets internes du thème : horloge, état du système, recherche. */
final class Builtins {
    static final String CLOCK = "clock";
    static final String STATUS = "status";
    static final String SEARCH = "search";
    static final String WEATHER = "weather";

    interface Host {
        void openSearch();
        int appCount();
        Bitmap star();
        void pickWeatherCity();
        void showWeatherDetails();
    }

    interface Updatable { void update(); }

    static int[] span(String name) {
        if (SEARCH.equals(name)) return new int[]{4, 1};
        if (WEATHER.equals(name)) return new int[]{4, 2};
        return new int[]{4, 2};
    }

    static String title(String name) {
        if (CLOCK.equals(name)) return "Horloge";
        if (STATUS.equals(name)) return "Panneau d'état";
        if (WEATHER.equals(name)) return "Météo";
        return "Recherche d'applications";
    }

    static String description(String name) {
        if (CLOCK.equals(name)) return "Heure, date et message du troubadour";
        if (STATUS.equals(name)) return "Batterie et nombre d'applications";
        return "Ouvre le tiroir avec le clavier";
    }

    static View create(Context c, String name, Host host) {
        if (CLOCK.equals(name)) return new ClockView(c);
        if (STATUS.equals(name)) return new StatusView(c, host);
        if (SEARCH.equals(name)) return new SearchView(c, host);
        if (WEATHER.equals(name)) return new WeatherView(c, host);
        return null;
    }

    private static TextView text(Context c, String s, android.graphics.Typeface tf, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    static final class ClockView extends LinearLayout implements Updatable {
        private static final String TROUBADOUR_URL = "https://republiquehagridienne.com/rsh-neon/android/troubadour.txt";
        private static final String DEFAULT_MSG = "Bienvenue dans le futur !";
        private static final long REFRESH_MS = 10 * 60 * 1000L;
        private static long lastTry = 0;
        private static boolean loading = false;
        private final TextView time, date, tag;

        ClockView(Context c) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            time = text(c, "00:00", Theme.vt323, 80, Theme.CYAN);
            time.setShadowLayer(1f, Theme.dp(c, 4), Theme.dp(c, 4), Theme.PINK);
            date = text(c, "", Theme.orbitron, 13, Theme.TEXT);
            tag = text(c, cachedMessage(c), Theme.vt323, 22, Theme.GOLD);
            tag.setGravity(Gravity.CENTER);
            tag.setMaxLines(2);
            tag.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // largeur pleine + texte centré ; l'ombre (4 dp) décale visuellement l'heure, on compense de moitié
            time.setGravity(Gravity.CENTER);
            time.setPadding(0, 0, Theme.dp(c, 4), 0);
            date.setGravity(Gravity.CENTER);
            addView(time, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(date, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Theme.dp(c, 6);
            addView(tag, lp);
            update();
        }

        /** Adapte les textes à la taille du widget (redimensionnable) : l'heure suit la plus petite dimension. */
        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w <= 0 || h <= 0) return;
            float dens = getResources().getDisplayMetrics().density;
            float wdp = w / dens, hdp = h / dens;
            float s = Math.max(34f, Math.min(110f, Math.min(hdp * 0.46f, wdp / 2.5f)));
            time.setTextSize(TypedValue.COMPLEX_UNIT_SP, s);
            date.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10f, Math.min(18f, s * 0.17f)));
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(14f, Math.min(26f, s * 0.28f)));
            tag.setVisibility(hdp < 120f ? View.GONE : View.VISIBLE);
        }

        private static String cachedMessage(Context c) {
            String m = c.getSharedPreferences("rh_launcher", Context.MODE_PRIVATE).getString("troubadour2", null);
            return (m == null || m.length() == 0) ? DEFAULT_MSG : m;
        }

        /** Télécharge le message (UTF-8) ; en cas d'échec (hors ligne…), le dernier message en cache reste affiché. */
        private void refreshMessage() {
            long now = System.currentTimeMillis();
            if (loading || now - lastTry < REFRESH_MS) return;
            loading = true;
            lastTry = now;
            final Context app = getContext().getApplicationContext();
            new Thread(new Runnable() {
                public void run() {
                    String msg = null;
                    java.net.HttpURLConnection con = null;
                    try {
                        con = (java.net.HttpURLConnection) new java.net.URL(TROUBADOUR_URL).openConnection();
                        con.setConnectTimeout(6000);
                        con.setReadTimeout(6000);
                        if (con.getResponseCode() == 200) {
                            java.io.InputStream in = con.getInputStream();
                            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                            byte[] buf = new byte[1024];
                            int n, total = 0;
                            while ((n = in.read(buf)) > 0 && total < 8192) { out.write(buf, 0, n); total += n; }
                            in.close();
                            byte[] raw = out.toByteArray();
                            String t;
                            try { // UTF-8 strict ; si le fichier n'est pas valide en UTF-8, c'est du Windows-1252 (ANSI)
                                t = java.nio.charset.Charset.forName("UTF-8").newDecoder()
                                        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                                        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                                        .decode(java.nio.ByteBuffer.wrap(raw)).toString();
                            } catch (java.nio.charset.CharacterCodingException e) {
                                t = new String(raw, "windows-1252");
                            }
                            if (t.length() > 0 && t.charAt(0) == '\uFEFF') t = t.substring(1); // BOM
                            t = t.replaceAll("\\s+", " ").trim();
                            if (t.length() > 0 && !t.startsWith("<")) {
                                if (t.length() > 200) t = t.substring(0, 200);
                                msg = t;
                            }
                        }
                    } catch (Exception ignored) {
                        msg = null;
                    } finally {
                        if (con != null) con.disconnect();
                        loading = false;
                    }
                    if (msg == null) {
                        lastTry = System.currentTimeMillis() - REFRESH_MS + 60 * 1000L; // nouvel essai dans 1 min
                        return;
                    }
                    app.getSharedPreferences("rh_launcher", Context.MODE_PRIVATE).edit().putString("troubadour2", msg).apply();
                    final String fm = msg;
                    tag.post(new Runnable() { public void run() { tag.setText(fm); } });
                }
            }).start();
        }

        public void update() {
            Date now = new Date();
            boolean h24 = DateFormat.is24HourFormat(getContext());
            time.setText(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now));
            date.setText(new SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(now)
                    .toUpperCase(Locale.getDefault()));
            refreshMessage();
        }
    }

    static final class StatusView extends FrameLayout implements Updatable {
        private final SegmentBar bar;
        private final TextView pct, stats;
        private final Host host;

        StatusView(Context c, Host host) {
            super(c);
            this.host = host;
            LinearLayout panel = new LinearLayout(c);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(Theme.panel(c, Theme.PANEL, Theme.CYAN, Theme.PINK, 4));
            int p = Theme.dp(c, 12), sh = Theme.dp(c, 4);
            panel.setPadding(p, p, p + sh, p + sh);

            LinearLayout titleRow = new LinearLayout(c);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            ImageView star = new ImageView(c);
            star.setImageBitmap(host.star());
            titleRow.addView(star, new LinearLayout.LayoutParams(Theme.dp(c, 26), Theme.dp(c, 26)));
            TextView title = text(c, "COLIBRI NEON", Theme.pixel, 9, Theme.CYAN);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.leftMargin = Theme.dp(c, 10);
            titleRow.addView(title, tl);
            panel.addView(titleRow);

            LinearLayout bat = new LinearLayout(c);
            bat.setGravity(Gravity.CENTER_VERTICAL);
            bat.addView(text(c, "BATTERIE", Theme.vt323, 20, Theme.DIM));
            bar = new SegmentBar(c);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Theme.dp(c, 14), 1f);
            bp.setMargins(Theme.dp(c, 10), 0, Theme.dp(c, 10), 0);
            bat.addView(bar, bp);
            pct = text(c, "100 %", Theme.vt323, 22, Theme.TEXT);
            bat.addView(pct);
            LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            brp.topMargin = Theme.dp(c, 10);
            panel.addView(bat, brp);

            stats = text(c, "", Theme.vt323, 20, Theme.DIM);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.topMargin = Theme.dp(c, 4);
            panel.addView(stats, sp);

            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            fp.setMargins(Theme.dp(c, 4), 0, Theme.dp(c, 4), 0);
            addView(panel, fp);
            update();
        }

        public void update() {
            Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                if (level >= 0 && scale > 0) {
                    int v = Math.round(level * 100f / scale);
                    bar.setPercent(v);
                    pct.setText(v + " %" + (charging ? " +" : ""));
                }
            }
            stats.setText(host.appCount() + " applications installées");
        }
    }

    static final class SearchView extends FrameLayout {
        SearchView(Context c, final Host host) {
            super(c);
            TextView t = text(c, "> rechercher une application…", Theme.vt323, 24, Theme.DIM);
            t.setBackground(Theme.button(c, Theme.CYAN));
            t.setPadding(Theme.dp(c, 14), Theme.dp(c, 8), Theme.dp(c, 18), Theme.dp(c, 12));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setClickable(true);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { host.openSearch(); }
            });
            FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(c, 54), Gravity.CENTER);
            fp.setMargins(Theme.dp(c, 4), 0, Theme.dp(c, 7), 0);
            addView(t, fp);
        }
    }
}
