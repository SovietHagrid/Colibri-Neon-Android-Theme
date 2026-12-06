package com.republiquehagridienne.colibri;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Widget météo (données Open-Meteo, sans clé) au style néon du thème. */
final class WeatherView extends LinearLayout implements Builtins.Updatable {
    private static final long MAX_AGE = 30L * 60 * 1000;

    private final Prefs prefs;
    private final Builtins.Host host;
    private final TextView city, temp, cond, status;
    private final TextView[] detail = new TextView[4];
    private final LinearLayout right;
    private static volatile boolean inFlight;
    private static volatile long lastFail;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Glyph bigGlyph;
    private final TextView[] dayName = new TextView[3];
    private final TextView[] dayTemp = new TextView[3];
    private final Glyph[] dayGlyph = new Glyph[3];

    WeatherView(Context c, Builtins.Host host) {
        super(c);
        this.host = host;
        prefs = new Prefs(c);
        setOrientation(VERTICAL);
        setBackground(Theme.panel(c, Theme.PANEL, Theme.CYAN, Theme.PINK, 4));
        int p = Theme.dp(c, 12), sh = Theme.dp(c, 4);
        setPadding(p, Theme.dp(c, 8), p + sh, Theme.dp(c, 8) + sh);
        setClickable(true);
        setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { WeatherView.this.host.showWeatherDetails(); }
        });

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(VERTICAL);
        city = tv(c, "", Theme.orbitron, 11, Theme.GOLD);
        city.setSingleLine(true);
        city.setEllipsize(android.text.TextUtils.TruncateAt.END);
        temp = tv(c, "--°", Theme.vt323, 58, Theme.CYAN);
        temp.setShadowLayer(1f, Theme.dp(c, 3), Theme.dp(c, 3), Theme.PINK);
        cond = tv(c, "", Theme.vt323, 22, Theme.TEXT);
        cond.setSingleLine(true);
        cond.setEllipsize(android.text.TextUtils.TruncateAt.END);
        left.addView(city);
        left.addView(temp);
        left.addView(cond);
        top.addView(left, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        right = new LinearLayout(c);
        right.setOrientation(VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        bigGlyph = new Glyph(c);
        right.addView(bigGlyph, new LayoutParams(Theme.dp(c, 56), Theme.dp(c, 56)));
        for (int i = 0; i < detail.length; i++) {
            detail[i] = tv(c, "", Theme.vt323, 17, Theme.DIM);
            detail[i].setSingleLine(true);
            detail[i].setGravity(Gravity.CENTER);
            right.addView(detail[i], new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        top.addView(right, new LayoutParams(Theme.dp(c, 128), ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(top, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        status = tv(c, "", Theme.vt323, 18, Theme.PINK);
        status.setVisibility(GONE);
        addView(status);

        View sep = new View(c);
        sep.setBackgroundColor(Theme.withAlpha(Theme.CYAN, 110));
        LayoutParams sp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(c, 1));
        sp.topMargin = Theme.dp(c, 4);
        sp.bottomMargin = Theme.dp(c, 4);
        addView(sep, sp);

        LinearLayout days = new LinearLayout(c);
        for (int i = 0; i < 3; i++) {
            LinearLayout col = new LinearLayout(c);
            col.setGravity(Gravity.CENTER_VERTICAL);
            dayName[i] = tv(c, "", Theme.orbitron, 10, Theme.TEXT);
            dayGlyph[i] = new Glyph(c);
            dayTemp[i] = tv(c, "", Theme.vt323, 19, Theme.CYAN);
            LayoutParams gp = new LayoutParams(Theme.dp(c, 26), Theme.dp(c, 26));
            gp.leftMargin = Theme.dp(c, 4);
            gp.rightMargin = Theme.dp(c, 4);
            col.addView(dayName[i]);
            col.addView(dayGlyph[i], gp);
            col.addView(dayTemp[i]);
            days.addView(col, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        addView(days, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        render();
        update();
    }

    private static TextView tv(Context c, String s, android.graphics.Typeface tf, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    // ------------------------------------------------------------------ données

    public void update() {
        render();
        long now = System.currentTimeMillis();
        String key = prefs.weatherLat() + "," + prefs.weatherLon() + "|3";
        boolean stale = now - prefs.weatherTime() > MAX_AGE || !key.equals(prefs.weatherKey());
        // après un échec, on réessaie seulement au bout de 90 s
        if (stale && !inFlight && now - lastFail > 90000L) fetch(key);
    }

    private void fetch(final String key) {
        inFlight = true;
        final String url = "https://api.open-meteo.com/v1/forecast?latitude=" + prefs.weatherLat()
                + "&longitude=" + prefs.weatherLon()
                + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_gusts_10m,wind_direction_10m,pressure_msl,cloud_cover,precipitation,is_day"
                + "&hourly=temperature_2m,weather_code,precipitation_probability"
                + "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max&timezone=auto&forecast_days=7";
        final Prefs pr = prefs;
        new Thread(new Runnable() {
            public void run() {
                String body = null;
                for (int attempt = 0; attempt < 3 && body == null; attempt++) {
                    try {
                        String b = Http.get(url);
                        new JSONObject(b); // valide le JSON
                        body = b;
                    } catch (Exception ex) {
                        try { Thread.sleep(1500L * (attempt + 1)); } catch (InterruptedException ie) { break; }
                    }
                }
                // on enregistre ici, même si la vue a été recréée entre-temps
                if (body != null) pr.setWeatherCache(body, key);
                else lastFail = System.currentTimeMillis();
                inFlight = false;
                MAIN.post(new Runnable() {
                    public void run() { if (isAttachedToWindow()) render(); }
                });
            }
        }).start();
    }

    /** Force une actualisation au prochain passage. */
    static void resetFail() { lastFail = 0L; }

    private void render() {
        city.setText(prefs.weatherName().toUpperCase(Locale.getDefault()));
        String raw = prefs.weatherCache();
        boolean failed = lastFail > prefs.weatherTime();
        if (raw == null) {
            status.setText(failed ? "Pas de connexion" : "Chargement…");
            status.setVisibility(VISIBLE);
            return;
        }
        if (failed) {
            status.setText("Hors ligne · données de "
                    + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(prefs.weatherTime())));
            status.setVisibility(VISIBLE);
        } else {
            status.setVisibility(GONE);
        }
        try {
            JSONObject o = new JSONObject(raw);
            JSONObject cur = o.getJSONObject("current");
            boolean imp = prefs.weatherImperial();
            boolean adv = prefs.weatherAdvanced();
            int gs = Theme.dp(getContext(), adv ? 34 : 46);
            ViewGroup.LayoutParams glp = bigGlyph.getLayoutParams();
            if (glp.width != gs) {
                glp.width = gs;
                glp.height = gs;
                bigGlyph.setLayoutParams(glp);
            }
            temp.setText(deg(cur.getDouble("temperature_2m"), imp));
            int code = cur.getInt("weather_code");
            cond.setText(describe(code));
            bigGlyph.setCode(code);
            String hum = Math.round(cur.getDouble("relative_humidity_2m")) + "%";
            String[] lines;
            if (adv) {
                lines = new String[]{
                        "Ressenti " + deg(cur.getDouble("apparent_temperature"), imp),
                        "Vent " + speed(cur.getDouble("wind_speed_10m"), imp) + " " + compass(cur.optDouble("wind_direction_10m", 0)),
                        "Rafales " + speed(cur.optDouble("wind_gusts_10m", 0), imp),
                        pressure(cur.optDouble("pressure_msl", 0), imp) + " · " + hum};
            } else {
                lines = new String[]{
                        "Ressenti " + deg(cur.getDouble("apparent_temperature"), imp),
                        "Vent " + speed(cur.getDouble("wind_speed_10m"), imp),
                        "Humidité " + hum, ""};
            }
            for (int i = 0; i < detail.length; i++) {
                detail[i].setText(lines[i]);
                detail[i].setVisibility(lines[i].length() == 0 ? GONE : VISIBLE);
            }
            ViewGroup.LayoutParams rlp = right.getLayoutParams();
            int rw = Theme.dp(getContext(), adv ? 140 : 128);
            if (rlp.width != rw) { rlp.width = rw; right.setLayoutParams(rlp); }
            JSONObject d = o.getJSONObject("daily");
            JSONArray t = d.getJSONArray("time");
            JSONArray wc = d.getJSONArray("weather_code");
            JSONArray hi = d.getJSONArray("temperature_2m_max");
            JSONArray lo = d.getJSONArray("temperature_2m_min");
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat outFmt = new SimpleDateFormat("EEE", Locale.getDefault());
            for (int i = 0; i < 3; i++) {
                int k = i + 1; // jours suivants
                if (k >= t.length()) break;
                Date dt = in.parse(t.getString(k));
                String n = outFmt.format(dt).replace(".", "").toUpperCase(Locale.getDefault());
                dayName[i].setText(n);
                dayGlyph[i].setCode(wc.getInt(k));
                dayTemp[i].setText(Math.round(conv(hi.getDouble(k), imp)) + "/" + deg(lo.getDouble(k), imp));
            }
        } catch (Exception ex) {
            status.setText("Météo indisponible");
            status.setVisibility(VISIBLE);
        }
    }

    static double conv(double c, boolean imp) { return imp ? c * 9.0 / 5.0 + 32.0 : c; }

    static String deg(double c, boolean imp) { return Math.round(conv(c, imp)) + "°"; }

    static String speed(double kmh, boolean imp) {
        return imp ? Math.round(kmh * 0.621371) + " mph" : Math.round(kmh) + " km/h";
    }

    static String pressure(double hpa, boolean imp) {
        return imp ? String.format(Locale.US, "%.2f inHg", hpa * 0.02953) : Math.round(hpa) + " hPa";
    }

    static String compass(double deg) {
        String[] n = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};
        return n[(int) (Math.round(deg / 45.0) % 8)];
    }

    static String describe(int c) {
        if (c == 0) return "Ciel dégagé";
        if (c == 1) return "Plutôt dégagé";
        if (c == 2) return "Partiellement nuageux";
        if (c == 3) return "Couvert";
        if (c == 45 || c == 48) return "Brouillard";
        if (c >= 51 && c <= 55) return "Bruine";
        if (c == 56 || c == 57 || c == 66 || c == 67) return "Pluie verglaçante";
        if (c >= 61 && c <= 65) return "Pluie";
        if (c >= 71 && c <= 75 || c == 77) return "Neige";
        if (c >= 80 && c <= 82) return "Averses";
        if (c == 85 || c == 86) return "Averses de neige";
        if (c >= 95) return "Orage";
        return "—";
    }

    /** Requête HTTP GET minimale (utilisée aussi par le sélecteur de ville). */
    static final class Http {
        static String get(String u) throws Exception {
            HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
            con.setConnectTimeout(10000);
            con.setReadTimeout(10000);
            con.setRequestProperty("User-Agent", "RSHThemeNeon/0.2");
            con.setRequestProperty("Accept", "application/json");
            try {
                if (con.getResponseCode() != 200) throw new Exception("HTTP " + con.getResponseCode());
                InputStream in = con.getInputStream();
                BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[4096];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
                r.close();
                return sb.toString();
            } finally {
                con.disconnect();
            }
        }
    }

    // ------------------------------------------------------------------ pictogrammes pixel

    static final class Glyph extends View {
        private final Paint p = new Paint();
        private int code = 3;

        Glyph(Context c) {
            super(c);
            p.setAntiAlias(false);
        }

        void setCode(int c) {
            code = c;
            invalidate();
        }

        private void r(Canvas cv, float u, float l, float t, float rr, float b, int color) {
            p.setColor(color);
            cv.drawRect(l * u, t * u, rr * u, b * u, p);
        }

        private void cloud(Canvas cv, float u, float dx, float dy, int fill) {
            int sh = Theme.dark(fill, 0.45f);
            for (int pass = 0; pass < 2; pass++) {
                float o = pass == 0 ? 0.8f : 0f;
                int col = pass == 0 ? sh : fill;
                r(cv, u, 2 + dx + o, 8 + dy + o, 14 + dx + o, 12 + dy + o, col);
                r(cv, u, 4 + dx + o, 5 + dy + o, 10 + dx + o, 8 + dy + o, col);
                r(cv, u, 9 + dx + o, 6.5f + dy + o, 13 + dx + o, 8 + dy + o, col);
            }
        }

        private void sun(Canvas cv, float u, float dx, float dy, float s) {
            int g = Theme.GOLD;
            r(cv, u, dx + 5 * s, dy + 5 * s, dx + 11 * s, dy + 11 * s, g);
            r(cv, u, dx + 7.2f * s, dy + 1 * s, dx + 8.8f * s, dy + 3.4f * s, g);
            r(cv, u, dx + 7.2f * s, dy + 12.6f * s, dx + 8.8f * s, dy + 15 * s, g);
            r(cv, u, dx + 1 * s, dy + 7.2f * s, dx + 3.4f * s, dy + 8.8f * s, g);
            r(cv, u, dx + 12.6f * s, dy + 7.2f * s, dx + 15 * s, dy + 8.8f * s, g);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float u = Math.min(getWidth(), getHeight()) / 16f;
            int light = Theme.TEXT;
            int c = code;
            if (c == 0 || c == 1) {
                sun(cv, u, 0, 0, 1f);
            } else if (c == 2) {
                sun(cv, u, -1.5f * u, -2f * u, 0.8f);
                cloud(cv, u, 1.5f, 1.5f, light);
            } else if (c == 45 || c == 48) {
                for (int i = 0; i < 4; i++) r(cv, u, 2 + (i % 2) * 2, 4 + i * 3, 14 - (i % 2) * 2, 5.6f + i * 3, Theme.DIM);
            } else {
                int cl = (c >= 95) ? Theme.DIM : light;
                cloud(cv, u, 0, -2f, cl);
                if (c >= 71 && c <= 77 || c == 85 || c == 86) {
                    for (int i = 0; i < 3; i++) r(cv, u, 4 + i * 3.4f, 11.5f + (i % 2) * 2, 5.4f + i * 3.4f, 12.9f + (i % 2) * 2, 0xFFFFFFFF);
                } else if (c >= 95) {
                    int g = Theme.GOLD;
                    r(cv, u, 7, 10, 10, 11.6f, g);
                    r(cv, u, 6, 11.6f, 9, 13.2f, g);
                    r(cv, u, 7.5f, 13.2f, 9, 15.5f, g);
                } else if (c >= 51) {
                    for (int i = 0; i < 3; i++) r(cv, u, 4 + i * 3.4f, 11 + (i % 2) * 1.5f, 5.2f + i * 3.4f, 13.8f + (i % 2) * 1.5f, Theme.CYAN);
                }
            }
        }
    }
}
