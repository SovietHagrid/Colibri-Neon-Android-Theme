package com.republiquehagridienne.colibri;

import android.view.View;

import java.util.ArrayList;

/** Un élément posé sur une page d'accueil : raccourci d'app, widget Android ou widget interne. */
final class HomeItem {
    static final int APP = 0;
    static final int WIDGET = 1;
    static final int BUILTIN = 2;
    static final int FOLDER = 3;
    static final int SHORTCUT = 4; // lien web, raccourci d'application ou raccourci épinglé

    int type;
    int page, x, y, sx, sy;
    String data;      // id d'app "pkg/classe", id de widget, ou nom du widget interne
    View view;        // vue courante (non persistée)

    HomeItem(int type, int page, int x, int y, int sx, int sy, String data) {
        this.type = type;
        this.page = page;
        this.x = x;
        this.y = y;
        this.sx = sx;
        this.sy = sy;
        this.data = data;
    }

    String serialize() {
        return type + "|" + page + "|" + x + "|" + y + "|" + sx + "|" + sy + "|" + data;
    }

    static HomeItem parse(String line) {
        String[] p = line.split("\\|", 7);
        if (p.length < 7) return null;
        try {
            return new HomeItem(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5]), p[6]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String serializeAll(ArrayList<HomeItem> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(items.get(i).serialize());
        }
        return sb.toString();
    }

    static ArrayList<HomeItem> parseAll(String raw) {
        ArrayList<HomeItem> out = new ArrayList<HomeItem>();
        if (raw == null || raw.length() == 0) return out;
        String[] lines = raw.split("\n");
        for (int i = 0; i < lines.length; i++) {
            HomeItem it = parse(lines[i]);
            if (it != null) out.add(it);
        }
        return out;
    }
}
