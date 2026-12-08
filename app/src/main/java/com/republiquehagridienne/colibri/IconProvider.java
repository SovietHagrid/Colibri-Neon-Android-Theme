package com.republiquehagridienne.colibri;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.io.IOException;
import java.io.InputStream;

/**
 * Fournit les icônes thématisées : icône du pack « Hagridienne Néon » si une correspondance existe,
 * sinon une tuile néon générée (fond nuit, trait coloré, ombre dure) autour de l'icône d'origine.
 */
final class IconProvider {
    static final int SIZE = 192;

    private final Context ctx;
    private final PackageManager pm;
    private final IconIndex index = new IconIndex();
    private final LruCache<String, Bitmap> cache;
    private final LruCache<String, Bitmap> assetCache;
    private boolean ready;
    private Prefs prefs;

    void setPrefs(Prefs p) { prefs = p; }

    /** Noms (sans extension) de toutes les icônes du pack, pour le sélecteur. */
    java.util.ArrayList<String> allIconNames() {
        java.util.ArrayList<String> out = new java.util.ArrayList<String>();
        try {
            String[] l = ctx.getAssets().list("icons");
            for (int i = 0; l != null && i < l.length; i++) {
                if (l[i].endsWith(".webp")) out.add(l[i].substring(0, l[i].length() - 5));
            }
        } catch (IOException ignored) { }
        java.util.Collections.sort(out);
        return out;
    }

    IconProvider(Context c) {
        ctx = c.getApplicationContext();
        pm = ctx.getPackageManager();
        int budget = (int) Math.max(8L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6);
        cache = new LruCache<String, Bitmap>(budget) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return b.getByteCount();
            }
        };
        assetCache = new LruCache<String, Bitmap>(budget / 2) {
            @Override
            protected int sizeOf(String key, Bitmap b) {
                return b.getByteCount();
            }
        };
        try {
            InputStream a = ctx.getAssets().open("icon_index.txt");
            try { index.loadAliases(a); } finally { a.close(); }
            InputStream b = ctx.getAssets().open("package_map.txt");
            try { index.loadPackages(b); } finally { b.close(); }
            InputStream k = ctx.getAssets().open("keyword_map.txt");
            try { index.loadKeywords(k); } finally { k.close(); }
            ready = true;
        } catch (IOException e) {
            ready = false;
        }
    }

    void clear() {
        cache.evictAll();
    }

    Bitmap getCached(AppEntry e, int style) {
        return cache.get(e.id() + "#" + style);
    }

    Bitmap get(AppEntry e, int style) {
        String key = e.id() + "#" + style;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        String ov = prefs == null ? null : prefs.iconOverride(e.id());
        if (ov != null) {
            b = "@orig".equals(ov) ? original(e) : asset(ov);
        }
        if (b == null) b = (style == Prefs.STYLE_ORIGINAL) ? original(e) : themed(e);
        if (b != null) cache.put(key, b);
        return b;
    }

    /** Une icône du pack par son nom de fichier (sans extension). */
    Bitmap asset(String name) {
        Bitmap b = assetCache.get(name);
        if (b != null) return b;
        InputStream in = null;
        try {
            in = ctx.getAssets().open("icons/" + name + ".webp");
            b = BitmapFactory.decodeStream(in);
        } catch (IOException ex) {
            b = null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (IOException ignored) { }
            }
        }
        if (b != null) assetCache.put(name, b);
        return b;
    }

    boolean hasPackIcon(AppEntry e) {
        return ready && index.resolve(e.pkg, e.label) != null;
    }

    private Bitmap themed(AppEntry e) {
        if (ready) {
            String target = index.resolve(e.pkg, e.label);
            if (target != null) {
                Bitmap b = asset(target);
                if (b != null) return b;
            }
        }
        return tile(e);
    }

    private Drawable systemIcon(AppEntry e) {
        try {
            return pm.getActivityIcon(e.component());
        } catch (PackageManager.NameNotFoundException ex) {
            return pm.getDefaultActivityIcon();
        } catch (RuntimeException ex) {
            return pm.getDefaultActivityIcon();
        }
    }

    private Bitmap original(AppEntry e) {
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Drawable d = systemIcon(e);
        int pad = SIZE / 12;
        d.setBounds(pad, pad, SIZE - pad, SIZE - pad);
        d.draw(c);
        return b;
    }

    /** Tuile néon (mêmes proportions que les icônes du pack, grille de 128). */
    private Bitmap tile(AppEntry e) {
        float k = SIZE / 128f;
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        int accent = Theme.ACCENTS[(e.pkg.hashCode() & 0x7fffffff) % Theme.ACCENTS.length];

        RectF sh = new RectF(12 * k, 12 * k, 120 * k, 120 * k);
        p.setColor(Theme.dark(accent, 0.45f));
        c.drawRoundRect(sh, 5 * k, 5 * k, p);

        RectF body = new RectF(6 * k, 6 * k, 114 * k, 114 * k);
        p.setShader(new LinearGradient(body.left, body.top, body.right, body.bottom,
                0xFF0A1632, 0xFF140528, Shader.TileMode.CLAMP));
        c.drawRoundRect(body, 5 * k, 5 * k, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4 * k);
        p.setColor(accent);
        c.drawRoundRect(body, 5 * k, 5 * k, p);
        p.setStyle(Paint.Style.FILL);

        p.setColor(Theme.withAlpha(0xFFFFFFFF, 190));
        c.drawRect(97 * k, 15 * k, 100 * k, 18 * k, p);
        p.setColor(Theme.withAlpha(Theme.CYAN, 190));
        c.drawRect(96 * k, 95 * k, 98 * k, 97 * k, p);
        p.setColor(Theme.withAlpha(Theme.GOLD, 190));
        c.drawRect(14 * k, 58 * k, 16 * k, 60 * k, p);

        Drawable d = systemIcon(e);
        float half = 33 * k;
        d.setBounds(Math.round(60 * k - half), Math.round(60 * k - half),
                Math.round(60 * k + half), Math.round(60 * k + half));
        d.draw(c);
        return b;
    }

    /** Tuile néon d'un raccourci : icône d'origine au centre, sinon la première lettre du nom. */
    Bitmap shortcutTile(Bitmap glyph, String label, int accent) {
        float k = SIZE / 128f;
        Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF sh = new RectF(12 * k, 12 * k, 120 * k, 120 * k);
        p.setColor(Theme.dark(accent, 0.45f));
        c.drawRoundRect(sh, 5 * k, 5 * k, p);
        RectF body = new RectF(6 * k, 6 * k, 114 * k, 114 * k);
        p.setShader(new LinearGradient(body.left, body.top, body.right, body.bottom,
                0xFF0A1632, 0xFF140528, Shader.TileMode.CLAMP));
        c.drawRoundRect(body, 5 * k, 5 * k, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4 * k);
        p.setColor(accent);
        c.drawRoundRect(body, 5 * k, 5 * k, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.withAlpha(0xFFFFFFFF, 190));
        c.drawRect(97 * k, 15 * k, 100 * k, 18 * k, p);
        p.setColor(Theme.withAlpha(Theme.CYAN, 190));
        c.drawRect(96 * k, 95 * k, 98 * k, 97 * k, p);
        p.setColor(Theme.withAlpha(Theme.GOLD, 190));
        c.drawRect(14 * k, 58 * k, 16 * k, 60 * k, p);
        if (glyph != null) {
            float half = 33 * k;
            c.drawBitmap(glyph, null, new RectF(60 * k - half, 60 * k - half, 60 * k + half, 60 * k + half), p);
        } else {
            String t = label == null || label.trim().length() == 0 ? "?" : label.trim().substring(0, 1).toUpperCase();
            p.setTypeface(Theme.vt323);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(78 * k);
            p.setColor(Theme.dark(accent, 0.55f));
            c.drawText(t, 63 * k, 83 * k, p);
            p.setColor(accent);
            c.drawText(t, 60 * k, 80 * k, p);
        }
        return b;
    }
}
