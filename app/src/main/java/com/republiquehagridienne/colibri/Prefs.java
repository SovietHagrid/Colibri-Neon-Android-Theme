package com.republiquehagridienne.colibri;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;

/** Réglages du launcher. */
final class Prefs {
    static final int STYLE_NEON = 0;
    static final int STYLE_ORIGINAL = 1;

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences("rh_launcher", Context.MODE_PRIVATE);
    }

    int columns() { return sp.getInt("columns", 4); }
    void setColumns(int n) { sp.edit().putInt("columns", Math.max(3, Math.min(6, n))).apply(); }

    boolean labels() { return sp.getBoolean("labels", true); }
    void setLabels(boolean b) { sp.edit().putBoolean("labels", b).apply(); }

    int style() { return sp.getInt("style", STYLE_NEON); }
    void setStyle(int s) { sp.edit().putInt("style", s).apply(); }

    boolean showHidden() { return sp.getBoolean("show_hidden", false); }
    void setShowHidden(boolean b) { sp.edit().putBoolean("show_hidden", b).apply(); }

    String iconOverride(String id) { return sp.getString("io_" + id, null); }
    void setIconOverride(String id, String v) {
        if (v == null) sp.edit().remove("io_" + id).apply();
        else sp.edit().putString("io_" + id, v).apply();
    }

    String foldersRaw() { return sp.getString("folders", ""); }
    void setFoldersRaw(String s) { sp.edit().putString("folders", s).apply(); }

    void forceWeatherRefresh() { sp.edit().putLong("w_time", 0L).apply(); }

    boolean weatherImperial() { return sp.getBoolean("w_imp", false); }
    void setWeatherImperial(boolean b) { sp.edit().putBoolean("w_imp", b).apply(); }
    boolean weatherAdvanced() { return sp.getBoolean("w_adv", false); }
    void setWeatherAdvanced(boolean b) { sp.edit().putBoolean("w_adv", b).apply(); }

    String weatherName() { return sp.getString("w_name", "Montréal"); }
    String weatherLat() { return sp.getString("w_lat", "45.5019"); }
    String weatherLon() { return sp.getString("w_lon", "-73.5674"); }
    String weatherCache() { return sp.getString("w_cache", null); }
    String weatherKey() { return sp.getString("w_key", ""); }
    long weatherTime() { return sp.getLong("w_time", 0L); }
    void setWeatherCity(String name, String lat, String lon) {
        sp.edit().putString("w_name", name).putString("w_lat", lat).putString("w_lon", lon)
                .putLong("w_time", 0L).remove("w_cache").remove("w_key").apply();
    }
    boolean weatherAuto() { return sp.getBoolean("w_auto", false); }
    int deskGrid() { return sp.getInt(ns + "desk_grid", 0); }
    void setDeskGrid(int v) { sp.edit().putInt(ns + "desk_grid", v).apply(); }
    boolean deskSized() { return sp.getBoolean(ns + "desk_sized", false); }
    void setDeskSized(boolean b) { sp.edit().putBoolean(ns + "desk_sized", b).apply(); }
    boolean updCheck() { return sp.getBoolean("upd_check", true); }
    void setUpdCheck(boolean b) { sp.edit().putBoolean("upd_check", b).apply(); }
    long updTime() { return sp.getLong("upd_time", 0L); }
    void setUpdTime(long t) { sp.edit().putLong("upd_time", t).apply(); }
    String updNotified() { return sp.getString("upd_notified", ""); }
    void setUpdNotified(String s) { sp.edit().putString("upd_notified", s).apply(); }
    boolean updAsked() { return sp.getBoolean("upd_asked", false); }
    void setUpdAsked(boolean b) { sp.edit().putBoolean("upd_asked", b).apply(); }
    boolean wallAnim() { return sp.getBoolean("wall_anim", true); }
    void setWallAnim(boolean b) { sp.edit().putBoolean("wall_anim", b).apply(); }
    boolean wallCustom() { return sp.getBoolean("wall_custom", false); }
    void setWallCustom(boolean b) { sp.edit().putBoolean("wall_custom", b).apply(); }
    void setWeatherAuto(boolean b) { sp.edit().putBoolean("w_auto", b).apply(); }
    long weatherLocTime() { return sp.getLong("w_loctime", 0L); }
    void setWeatherLocTime(long t) { sp.edit().putLong("w_loctime", t).apply(); }
    /** Position automatique : change la ville sans vider le cache si on n'a pas bougé. */
    void setWeatherPlace(String name, String lat, String lon) {
        sp.edit().putString("w_name", name).putString("w_lat", lat).putString("w_lon", lon).apply();
    }
    void setWeatherCache(String json, String key) {
        sp.edit().putString("w_cache", json).putString("w_key", key)
                .putLong("w_time", System.currentTimeMillis()).apply();
    }

    boolean dockInitialised() { return sp.getBoolean("dock_init", false); }

    ArrayList<String> dock() { return readList("dock"); }
    void setDock(ArrayList<String> ids) {
        writeList("dock", ids);
        sp.edit().putBoolean("dock_init", true).apply();
    }

    LinkedHashSet<String> hidden() { return new LinkedHashSet<String>(readList("hidden")); }
    void setHidden(LinkedHashSet<String> ids) { writeList("hidden", new ArrayList<String>(ids)); }

    // ---- accueil (pages, éléments)
    // profil : "" = téléphone, "d_" = mode bureau (accueil séparé)
    private String ns = "";
    void setDesk(boolean desk) { ns = desk ? "d_" : ""; }

    /** 0 = désactivé, 1 = activé, 2 = automatique (tablettes). */
    int deskMode() { return sp.getInt("desk_mode", 0); }
    void setDeskMode(int m) { sp.edit().putInt("desk_mode", m).apply(); }

    int homeCols() { return sp.getInt(ns + "home_cols", 0); }
    void setHomeCols(int n) { sp.edit().putInt(ns + "home_cols", n).apply(); }

    int homePages() { return sp.getInt(ns + "home_pages", 2); }
    void setHomePages(int n) { sp.edit().putInt(ns + "home_pages", Math.max(1, n)).apply(); }

    int homeRows() { return sp.getInt(ns + "home_rows", 0); }
    void setHomeRows(int n) { sp.edit().putInt(ns + "home_rows", n).apply(); }

    boolean homeInitialised() { return sp.getBoolean(ns + "home_init", false); }
    String homeItemsRaw() { return sp.getString(ns + "home_items", ""); }
    void setHomeItemsRaw(String raw) { sp.edit().putString(ns + "home_items", raw).putBoolean(ns + "home_init", true).apply(); }

    boolean lockHome() { return sp.getBoolean("lock_home", false); }
    void setLockHome(boolean b) { sp.edit().putBoolean("lock_home", b).apply(); }

    private ArrayList<String> readList(String key) {
        ArrayList<String> out = new ArrayList<String>();
        String s = sp.getString(key, "");
        if (s.length() == 0) return out;
        String[] parts = s.split("\n");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() > 0) out.add(parts[i]);
        }
        return out;
    }

    private void writeList(String key, ArrayList<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(ids.get(i));
        }
        sp.edit().putString(key, sb.toString()).apply();
    }
}
