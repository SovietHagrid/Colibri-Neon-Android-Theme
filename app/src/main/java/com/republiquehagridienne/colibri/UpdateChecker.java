package com.republiquehagridienne.colibri;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Vérifie s'il existe une publication plus récente sur GitHub et prévient l'utilisateur par une notification.
 * Aucune donnée personnelle n'est envoyée : une simple requête GET publique à l'API GitHub.
 */
final class UpdateChecker {
    private static final String CHANNEL_ID = "updates";

    interface Callback {
        /** tag == null : échec réseau ; sinon tag/url de la dernière publication et indicateur « plus récente ». */
        void onResult(String tag, String url, boolean newer);
    }

    private UpdateChecker() { }

    static void check(final Context app, final Handler ui, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                String tag = null, url = null;
                boolean newer = false;
                HttpURLConnection con = null;
                try {
                    con = (HttpURLConnection) new URL(Config.LATEST_RELEASE_API).openConnection();
                    con.setConnectTimeout(8000);
                    con.setReadTimeout(8000);
                    con.setRequestProperty("Accept", "application/vnd.github+json");
                    con.setRequestProperty("User-Agent", "Colibri-Neon-Launcher");
                    if (con.getResponseCode() == 200) {
                        InputStream in = con.getInputStream();
                        ByteArrayOutputStream out = new ByteArrayOutputStream();
                        byte[] buf = new byte[4096];
                        int n, total = 0;
                        while ((n = in.read(buf)) > 0 && total < 262144) { out.write(buf, 0, n); total += n; }
                        in.close();
                        JSONObject o = new JSONObject(new String(out.toByteArray(), "UTF-8"));
                        tag = o.optString("tag_name", "");
                        url = o.optString("html_url", Config.SOURCE_URL + "/releases");
                        if (tag.length() == 0) tag = null;
                        else newer = isNewer(tag, currentVersion(app));
                    }
                } catch (Exception ignored) {
                    tag = null;
                } finally {
                    if (con != null) con.disconnect();
                }
                final String ft = tag, fu = url;
                final boolean fn = newer;
                ui.post(new Runnable() { public void run() { cb.onResult(ft, fu, fn); } });
            }
        }).start();
    }

    static String currentVersion(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    /** Compare « v0.3.1 » avec « 0.2.0 » segment par segment. */
    static boolean isNewer(String remote, String local) {
        int[] a = parse(remote), b = parse(local);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static int[] parse(String v) {
        String[] parts = v.replaceAll("^[^0-9]*", "").split("[^0-9]+");
        int[] r = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { r[i] = parts[i].length() == 0 ? 0 : Integer.parseInt(parts[i]); } catch (NumberFormatException e) { r[i] = 0; }
        }
        return r;
    }

    /** Publie la notification « nouvelle version » ; un appui ouvre la page de la publication. */
    static void notifyUpdate(Context c, String tag, String url) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                // API 26+ : canal obligatoire (appels par réflexion, le projet se compile contre l'API 23)
                Class<?> chCls = Class.forName("android.app.NotificationChannel");
                Object ch = chCls.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance(CHANNEL_ID, "Mises à jour", 3);
                nm.getClass().getMethod("createNotificationChannel", chCls).invoke(nm, ch);
                b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, CHANNEL_ID);
            } else {
                b = new Notification.Builder(c);
            }
            Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.setSmallIcon(android.R.drawable.stat_notify_more)
                    .setContentTitle("Colibri Neon : mise à jour disponible")
                    .setContentText("Version " + tag + " (installée : " + currentVersion(c) + ")")
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            nm.notify(4401, b.build());
        } catch (Exception ignored) {
            // notification impossible : on reste silencieux, le bouton des réglages permet de revérifier
        }
    }
}
