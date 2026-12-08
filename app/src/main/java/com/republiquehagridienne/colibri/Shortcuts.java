package com.republiquehagridienne.colibri;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Random;

/** Raccourcis posés sur l'accueil : lien web, raccourci d'application (Intent) ou raccourci épinglé (Android 8+). */
final class Shortcuts {
    static final int URL = 0;     // payload = adresse web
    static final int INTENT = 1;  // payload = Intent sérialisé (Intent.toUri)
    static final int PIN = 2;     // payload = paquet + "\n" + identifiant du raccourci (LauncherApps)

    static final class Sc {
        String id;
        int kind;
        int color;     // index dans Theme.ACCENTS
        String label;
        String payload;
    }

    private final Context ctx;
    private final SharedPreferences sp;
    private final ArrayList<Sc> all = new ArrayList<Sc>();

    Shortcuts(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("rh_launcher", Context.MODE_PRIVATE);
        load();
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); } catch (Exception e) { return ""; }
    }

    private static String dec(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return ""; }
    }

    private void load() {
        all.clear();
        String raw = sp.getString("shortcuts", "");
        if (raw.length() == 0) return;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String[] p = lines[i].split("\\|", 5);
            if (p.length < 5) continue;
            try {
                Sc s = new Sc();
                s.id = p[0];
                s.kind = Integer.parseInt(p[1]);
                s.color = Integer.parseInt(p[2]);
                s.label = dec(p[3]);
                s.payload = dec(p[4]);
                all.add(s);
            } catch (NumberFormatException ignored) { }
        }
    }

    private void save() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            Sc s = all.get(i);
            if (i > 0) sb.append('\n');
            sb.append(s.id).append('|').append(s.kind).append('|').append(s.color).append('|')
                    .append(enc(s.label)).append('|').append(enc(s.payload));
        }
        sp.edit().putString("shortcuts", sb.toString()).apply();
    }

    Sc get(String id) {
        for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(id)) return all.get(i);
        return null;
    }

    Sc add(int kind, String label, String payload) {
        Sc s = new Sc();
        s.id = Long.toHexString(System.currentTimeMillis()) + Integer.toHexString(new Random().nextInt(0xfff));
        s.kind = kind;
        s.label = label == null || label.trim().length() == 0 ? "Raccourci" : label.trim();
        s.payload = payload;
        s.color = (s.label.hashCode() & 0x7fffffff) % Theme.ACCENTS.length;
        all.add(s);
        save();
        return s;
    }

    void remove(String id) {
        Sc s = get(id);
        if (s == null) return;
        all.remove(s);
        save();
        iconFile(id).delete();
    }

    // ---- icône d'origine du raccourci (facultative), enregistrée en PNG dans le dossier privé de l'app

    File iconFile(String id) { return new File(ctx.getFilesDir(), "shortcut_" + id + ".png"); }

    void saveIcon(String id, Bitmap b) {
        if (b == null) return;
        try {
            FileOutputStream out = new FileOutputStream(iconFile(id));
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
        } catch (Exception ignored) { }
    }

    Bitmap loadIcon(String id) {
        File f = iconFile(id);
        if (!f.exists()) return null;
        try { return BitmapFactory.decodeFile(f.getAbsolutePath()); } catch (RuntimeException e) { return null; }
    }

    // ---- raccourcis en attente de placement sur l'accueil (demandes d'épinglage reçues d'autres apps)

    void addPending(String id) {
        String cur = sp.getString("shortcuts_pending", "");
        sp.edit().putString("shortcuts_pending", cur.length() == 0 ? id : cur + "," + id).apply();
    }

    ArrayList<String> takePending() {
        ArrayList<String> out = new ArrayList<String>();
        String cur = sp.getString("shortcuts_pending", "");
        if (cur.length() == 0) return out;
        sp.edit().remove("shortcuts_pending").apply();
        String[] p = cur.split(",");
        for (int i = 0; i < p.length; i++) if (p[i].length() > 0) out.add(p[i]);
        return out;
    }
}
