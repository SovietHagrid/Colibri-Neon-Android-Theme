package com.republiquehagridienne.colibri;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Accès aux raccourcis d'applications (LauncherApps, Android 7.1 et 8.0+) par réflexion : le projet se compile
 * contre l'API 23. Toutes les méthodes échouent en silence (liste vide / false / null) si l'appareil ne les
 * propose pas, ou si le launcher n'est pas l'application d'accueil par défaut.
 */
final class ShortcutCompat {
    static final class Info {
        String pkg, id, label;
        Object raw;
    }

    private static final String LA = "android.content.pm.LauncherApps";
    private static final String SQ = "android.content.pm.LauncherApps$ShortcutQuery";
    private static final String SI = "android.content.pm.ShortcutInfo";
    private static final int FLAGS = 1 | 2 | 8; // dynamiques, épinglés, déclarés dans le manifeste

    private ShortcutCompat() { }

    static boolean available(Context c) {
        return Build.VERSION.SDK_INT >= 25 && c.getSystemService("launcherapps") != null;
    }

    /** Raccourcis proposés par une application (appui long sur son icône dans les autres launchers). */
    static ArrayList<Info> list(Context c, String pkg) {
        ArrayList<Info> out = new ArrayList<Info>();
        if (!available(c)) return out;
        try {
            Object la = c.getSystemService("launcherapps");
            Class<?> sq = Class.forName(SQ);
            Object q = sq.newInstance();
            sq.getMethod("setPackage", String.class).invoke(q, pkg);
            sq.getMethod("setQueryFlags", int.class).invoke(q, FLAGS);
            List<?> l = (List<?>) Class.forName(LA).getMethod("getShortcuts", sq, UserHandle.class)
                    .invoke(la, q, Process.myUserHandle());
            if (l == null) return out;
            for (int i = 0; i < l.size(); i++) {
                Info in = toInfo(l.get(i));
                if (in != null) out.add(in);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static Info toInfo(Object si) {
        try {
            Class<?> c = Class.forName(SI);
            Object en = c.getMethod("isEnabled").invoke(si);
            if (en instanceof Boolean && !((Boolean) en)) return null;
            Info in = new Info();
            in.raw = si;
            in.id = (String) c.getMethod("getId").invoke(si);
            in.pkg = (String) c.getMethod("getPackage").invoke(si);
            CharSequence sl = (CharSequence) c.getMethod("getShortLabel").invoke(si);
            CharSequence ll = (CharSequence) c.getMethod("getLongLabel").invoke(si);
            in.label = sl != null ? sl.toString() : (ll != null ? ll.toString() : in.id);
            return in;
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean start(Context c, String pkg, String id) {
        if (!available(c)) return false;
        try {
            Object la = c.getSystemService("launcherapps");
            Class.forName(LA).getMethod("startShortcut", String.class, String.class, Rect.class, Bundle.class, UserHandle.class)
                    .invoke(la, pkg, id, null, null, Process.myUserHandle());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static Bitmap icon(Context c, Info in) {
        if (in == null || in.raw == null || !available(c)) return null;
        try {
            Object la = c.getSystemService("launcherapps");
            Drawable d = (Drawable) Class.forName(LA).getMethod("getShortcutIconDrawable", Class.forName(SI), int.class)
                    .invoke(la, in.raw, c.getResources().getDisplayMetrics().densityDpi);
            return toBitmap(d);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Retrouve un raccourci par identifiant (pour rafraîchir son icône). */
    static Info find(Context c, String pkg, String id) {
        if (!available(c)) return null;
        try {
            Object la = c.getSystemService("launcherapps");
            Class<?> sq = Class.forName(SQ);
            Object q = sq.newInstance();
            sq.getMethod("setPackage", String.class).invoke(q, pkg);
            sq.getMethod("setShortcutIds", List.class).invoke(q, Collections.singletonList(id));
            sq.getMethod("setQueryFlags", int.class).invoke(q, FLAGS);
            List<?> l = (List<?>) Class.forName(LA).getMethod("getShortcuts", sq, UserHandle.class)
                    .invoke(la, q, Process.myUserHandle());
            if (l != null && l.size() > 0) return toInfo(l.get(0));
        } catch (Throwable ignored) { }
        return null;
    }

    /**
     * Traite une demande d'épinglage (« Ajouter à l'écran d'accueil » dans une autre app) : l'accepte et renvoie le
     * raccourci, ou null s'il ne s'agit pas d'un raccourci ou en cas d'échec.
     */
    static Info acceptPin(Context c, Intent intent) {
        if (Build.VERSION.SDK_INT < 26) return null;
        try {
            Object la = c.getSystemService("launcherapps");
            Object req = Class.forName(LA).getMethod("getPinItemRequest", Intent.class).invoke(la, intent);
            if (req == null) return null;
            Class<?> rc = req.getClass();
            int type = (Integer) rc.getMethod("getRequestType").invoke(req);
            if (type != 1) return null; // 1 = raccourci (2 = widget : non géré ici)
            Object si = rc.getMethod("getShortcutInfo").invoke(req);
            Info in = toInfo(si);
            if (in == null) return null;
            Object ok = rc.getMethod("accept").invoke(req);
            if (ok instanceof Boolean && !((Boolean) ok)) return null;
            return in;
        } catch (Throwable t) {
            return null;
        }
    }

    static Bitmap toBitmap(Drawable d) {
        if (d == null) return null;
        int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 192;
        int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 192;
        if (w > 512) { h = h * 512 / w; w = 512; }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        d.setBounds(0, 0, w, h);
        d.draw(cv);
        return b;
    }
}
