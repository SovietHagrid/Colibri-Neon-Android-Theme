package com.republiquehagridienne.colibri;

import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.ArrayList;
import java.util.Random;

/** Fond « Nuit hagridienne » : dégradé nuit, nébuleuse rose, étoiles et fines lignes de balayage. */
final class NeonBackground extends View {
    private Bitmap art;
    private Bitmap photo;      // image personnalisée (source)
    private Bitmap photoFit;   // image recadrée à la taille de l'écran

    // ---- animation
    private static final class Twinkle {
        Bitmap sprite; float x, y, phase, speed, min;
    }
    private static final class Meteor {
        float x, y, vx, vy, len, born, dur;
    }
    private final ArrayList<Twinkle> twinkles = new ArrayList<Twinkle>();
    private final ArrayList<Meteor> meteors = new ArrayList<Meteor>();
    private final Paint dyn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random mrnd = new Random();
    private final PorterDuffXfermode screen = new PorterDuffXfermode(PorterDuff.Mode.SCREEN);
    private boolean animated = true;
    private boolean attached = false;
    private boolean winVisible = true;
    private long nextMeteor = 0;
    private float scale = 1f;

    /** Active ou coupe l'animation (étoiles qui scintillent, étoiles filantes). */
    void setAnimated(boolean on) {
        animated = on;
        invalidate();
    }

    private boolean shouldRun() {
        if (!animated || !attached || !winVisible || photoFit != null) return false;
        try {
            PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isPowerSaveMode()) return false;
        } catch (RuntimeException ignored) { }
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        winVisible = v == View.VISIBLE;
        if (winVisible) invalidate();
    }

    NeonBackground(Context c) {
        super(c);
    }

    /** Définit (ou retire, si null) un fond d'écran personnalisé. */
    void setPhoto(Bitmap b) {
        photo = b;
        photoFit = null;
        if (b != null && getWidth() > 0) fitPhoto(getWidth(), getHeight());
        invalidate();
    }

    private void fitPhoto(int w, int h) {
        float s = Math.max(w / (float) photo.getWidth(), h / (float) photo.getHeight());
        int sw = Math.max(w, Math.round(photo.getWidth() * s));
        int sh = Math.max(h, Math.round(photo.getHeight() * s));
        Bitmap scaled = Bitmap.createScaledBitmap(photo, sw, sh, true);
        photoFit = Bitmap.createBitmap(scaled, (sw - w) / 2, (sh - h) / 2, w, h);
        if (scaled != photoFit) scaled.recycle();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w <= 0 || h <= 0) return;
        if (photo != null) fitPhoto(w, h);
        art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(art);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float k = w / 1080f; // toutes les tailles sont calibrées pour 1080 px de large

        // ciel : dégradé nuit -> violet
        p.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF020818, 0xFF050B22, 0xFF120A33, 0xFF2A0B46},
                new float[]{0f, 0.45f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // nébuleuses
        blob(c, p, w * 0.80f, h * 1.00f, h * 0.45f, Theme.PINK, 110);
        blob(c, p, w * 0.05f, h * 0.30f, h * 0.34f, Theme.CYAN, 46);
        blob(c, p, w * 0.90f, h * 0.18f, h * 0.24f, 0xFF783CFF, 48);
        blob(c, p, w * 0.30f, h * 0.62f, h * 0.27f, 0xFFA01EC8, 38);

        Random rnd = new Random(1917);

        // Voie lactée : bande diagonale de petites étoiles
        double ang = Math.toRadians(-62);
        float cx = w * 0.5f, cy = h * 0.42f;
        float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
        for (int i = 0; i < 40; i++) {
            float u = -h * 0.5f + i * h * 0.025f;
            blob(c, p, cx + u * ca, cy + u * sa, w * 0.2f, 0xFF96AAFF, 9);
        }
        for (int i = 0; i < 2200; i++) {
            float u = (float) rnd.nextGaussian() * h * 0.32f;
            float v = (float) rnd.nextGaussian() * w * 0.12f;
            float x = cx + u * ca - v * sa, y = cy + u * sa + v * ca;
            p.setColor(Theme.withAlpha(0xFFD7E1FF, 70 + rnd.nextInt(150)));
            c.drawCircle(x, y, k * (rnd.nextInt(4) == 0 ? 1.6f : 0.9f), p);
        }

        // étoiles du champ
        int[] cols = {0xFFFFFFFF, 0xFFBED7FF, 0xFFFFEBBE, 0xFFFFAAE6, 0xFF96FAFF};
        for (int i = 0; i < 300; i++) {
            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
            float[] rs = {0.9f, 0.9f, 1f, 1.4f, 1.9f, 2.4f};
            float r = k * rs[rnd.nextInt(rs.length)];
            int col = cols[rnd.nextInt(cols.length)];
            if (r > 1.8f * k) blob(c, p, x, y, r * 4f, col, 45);
            p.setColor(Theme.withAlpha(col, 100 + rnd.nextInt(155)));
            c.drawCircle(x, y, r, p);
        }

        // ---- éléments animés : grosses étoiles à rayons et étoiles à cinq branches
        scale = k;
        twinkles.clear();
        meteors.clear();
        float[][] big = {
                {0.62f, 0.02f, 66}, {0.35f, 0.10f, 50}, {0.50f, 0.24f, 77}, {0.10f, 0.40f, 55},
                {0.45f, 0.50f, 44}, {0.88f, 0.58f, 60}, {0.23f, 0.72f, 48}, {0.80f, 0.80f, 42}};
        int[] bigCols = {Theme.GOLD, 0xFFFFFFFF, 0xFFFFFFFF, Theme.CYAN, 0xFFFFFFFF, Theme.GOLD, Theme.PINK, Theme.CYAN};
        for (int i = 0; i < big.length; i++) {
            float len = big[i][2] * k;
            int sz = (int) Math.ceil(len * 2.6f);
            Bitmap sp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sp);
            spikeStar(sc, p, sz / 2f, sz / 2f, len, bigCols[i], k);
            addTwinkle(sp, big[i][0] * w, big[i][1] * h, 0.6f);
        }
        float[][] five = {
                {0.18f, 0.14f, 22, 0.2f}, {0.78f, 0.34f, 26, -0.15f}, {0.90f, 0.90f, 20, 0.1f},
                {0.20f, 0.55f, 17, 0.3f}, {0.68f, 0.66f, 15, -0.3f}};
        int[] fiveCols = {Theme.GOLD, Theme.CYAN, Theme.PINK, 0xFFFFFFFF, Theme.GOLD};
        for (int i = 0; i < five.length; i++) {
            float R = five[i][2] * k;
            int sz = (int) Math.ceil(R * 4.6f);
            Bitmap sp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sp);
            fiveStar(sc, p, sz / 2f, sz / 2f, R, fiveCols[i], five[i][3]);
            addTwinkle(sp, five[i][0] * w, five[i][1] * h, 0.65f);
        }
        // petites étoiles qui scintillent (points lumineux)
        for (int i = 0; i < 45; i++) {
            int col = cols[rnd.nextInt(cols.length)];
            float r = k * (1.6f + rnd.nextFloat() * 1.4f);
            int sz = (int) Math.ceil(r * 10);
            Bitmap sp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(sp);
            blob(sc, p, sz / 2f, sz / 2f, r * 4.5f, col, 150);
            p.setColor(Theme.withAlpha(col, 255));
            sc.drawCircle(sz / 2f, sz / 2f, r, p);
            addTwinkle(sp, rnd.nextFloat() * w, rnd.nextFloat() * h, 0.3f);
        }

        // fines lignes de balayage
        p.setColor(0x10000000);
        float step = k * 9;
        for (float y = 0; y < h; y += step) c.drawRect(0, y, w, y + k * 2, p);
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static void blob(Canvas c, Paint p, float x, float y, float r, int col, int alpha) {
        p.setShader(new RadialGradient(x, y, r, Theme.withAlpha(col, alpha),
                Theme.withAlpha(col, 0), Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private static void spikeStar(Canvas c, Paint p, float x, float y, float len, int col, float k) {
        blob(c, p, x, y, len * 0.75f, col, 200);
        Path path = new Path();
        float w = Math.max(1.4f * k, len * 0.035f);
        p.setColor(Theme.withAlpha(col, 235));
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2;
            float ln = (i % 2 == 0) ? len : len * 0.62f;
            float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
            path.reset();
            path.moveTo(x - dy * w, y + dx * w);
            path.lineTo(x + dx * ln, y + dy * ln);
            path.lineTo(x + dy * w, y - dx * w);
            path.close();
            c.drawPath(path, p);
        }
        p.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, Math.max(2f * k, len * 0.07f), p);
    }

    private static void fiveStar(Canvas c, Paint p, float x, float y, float R, int col, float rot) {
        blob(c, p, x, y, R * 2.1f, col, 190);
        Path path = new Path();
        for (int i = 0; i < 10; i++) {
            float r = (i % 2 == 0) ? R : R * 0.42f;
            double a = rot + i * Math.PI / 5 - Math.PI / 2;
            float px = x + r * (float) Math.cos(a), py = y + r * (float) Math.sin(a);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(mix(col, 0xFFFFFFFF, 0.55f));
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, R * 0.08f));
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(col);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void addTwinkle(Bitmap sp, float x, float y, float min) {
        Twinkle t = new Twinkle();
        t.sprite = sp;
        t.x = x;
        t.y = y;
        t.phase = mrnd.nextFloat() * 6.283f;
        t.speed = 0.0008f + mrnd.nextFloat() * 0.0026f; // radians par ms
        t.min = min;
        twinkles.add(t);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (photoFit != null) {
            canvas.drawBitmap(photoFit, 0, 0, null);
            canvas.drawColor(0x66020818); // voile sombre pour garder les icônes lisibles
            return;
        }
        if (art == null) {
            canvas.drawColor(Theme.BG);
            return;
        }
        canvas.drawBitmap(art, 0, 0, null);
        boolean run = shouldRun();
        long now = SystemClock.uptimeMillis();

        dyn.setXfermode(screen);
        for (int i = 0; i < twinkles.size(); i++) {
            Twinkle t = twinkles.get(i);
            float a = 1f, sc = 1f, wave = 0.6f;
            if (run) {
                wave = 0.5f + 0.5f * (float) Math.sin(now * t.speed + t.phase);
                a = t.min + (1f - t.min) * wave;
                sc = 0.85f + 0.3f * wave;
            }
            float hw = t.sprite.getWidth() / 2f, hh = t.sprite.getHeight() / 2f;
            canvas.save();
            canvas.translate(t.x, t.y);
            canvas.scale(sc, sc);
            dyn.setAlpha((int) (255 * a));
            canvas.drawBitmap(t.sprite, -hw, -hh, dyn);
            if (run && wave > 0.55f) { // éclat : seconde passe additive au sommet du scintillement
                dyn.setAlpha((int) (255 * (wave - 0.55f) / 0.45f));
                canvas.drawBitmap(t.sprite, -hw, -hh, dyn);
            }
            canvas.restore();
        }
        dyn.setXfermode(null);
        dyn.setAlpha(255);

        if (run) {
            if (nextMeteor == 0) nextMeteor = now + 800;
            if (now >= nextMeteor && meteors.size() < 3) {
                spawnMeteor(now);
                nextMeteor = now + 1800 + mrnd.nextInt(4200);
            }
            for (int i = meteors.size() - 1; i >= 0; i--) {
                Meteor m = meteors.get(i);
                float t = (now - m.born) / m.dur;
                if (t >= 1f) {
                    meteors.remove(i);
                    continue;
                }
                drawMeteor(canvas, m, t);
            }
            postInvalidateDelayed(33);
        }
    }

    private void spawnMeteor(long now) {
        Meteor m = new Meteor();
        int w = getWidth(), h = getHeight();
        m.x = w * (0.25f + mrnd.nextFloat() * 0.85f);
        m.y = -h * 0.02f + h * 0.35f * mrnd.nextFloat();
        double ang = Math.toRadians(20 + mrnd.nextInt(25)); // tombe vers le bas à gauche
        float speed = scale * (900f + mrnd.nextInt(500));  // px par seconde
        m.vx = (float) -Math.cos(ang) * speed;
        m.vy = (float) Math.sin(ang) * speed;
        m.len = scale * (150f + mrnd.nextInt(130));
        m.born = now;
        m.dur = 900f + mrnd.nextInt(700);
        meteors.add(m);
    }

    private void drawMeteor(Canvas c, Meteor m, float t) {
        float secs = t * m.dur / 1000f;
        float hx = m.x + m.vx * secs, hy = m.y + m.vy * secs;
        float fade = t < 0.15f ? t / 0.15f : (t > 0.7f ? (1f - t) / 0.3f : 1f);
        float norm = (float) Math.sqrt(m.vx * m.vx + m.vy * m.vy);
        float ux = m.vx / norm, uy = m.vy / norm;
        int steps = 28;
        for (int i = 0; i < steps; i++) {
            float f = i / (float) steps;
            float px = hx - ux * m.len * f, py = hy - uy * m.len * f;
            float r = scale * (3.4f * (1f - f) + 0.6f);
            dyn.setColor(Theme.withAlpha(f < 0.25f ? 0xFFFFFFFF : 0xFFB4E6FF, (int) (255 * (1f - f) * (1f - f) * fade)));
            c.drawCircle(px, py, r, dyn);
        }
        dyn.setColor(Theme.withAlpha(0xFF96F5FF, (int) (90 * fade)));
        c.drawCircle(hx, hy, scale * 9f, dyn);
        dyn.setColor(Theme.withAlpha(0xFFFFFFFF, (int) (255 * fade)));
        c.drawCircle(hx, hy, scale * 3.6f, dyn);
        dyn.setColor(0xFFFFFFFF);
        dyn.setAlpha(255);
    }
}
