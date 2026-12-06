package com.republiquehagridienne.colibri;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;

/**
 * Logique pure (sans dépendance Android) qui associe une application Android
 * (nom de paquet + libellé) à une icône du pack « Hagridienne Néon ».
 *
 * Ordre de recherche :
 *  1. table paquet -> icône (exacte puis préfixes)
 *  2. le nom de paquet lui-même comme alias (ID Flatpak, etc.)
 *  3. le libellé de l'appli (variantes avec tirets, collées, sans mots génériques)
 *  4. les segments du nom de paquet
 *  5. mots-clés (libellé + paquet) : calculatrice, caméra, messages...
 *  6. chaque mot du libellé
 */
final class IconIndex {
    private final HashMap<String, String> alias = new HashMap<String, String>();
    private final HashMap<String, String> pkgExact = new HashMap<String, String>();
    private final ArrayList<String[]> pkgPrefix = new ArrayList<String[]>();
    private final ArrayList<String[]> keywords = new ArrayList<String[]>();

    private static final HashSet<String> STOP = new HashSet<String>(Arrays.asList(
            "google", "android", "apps", "app", "apk", "mobile", "client", "free", "pro", "lite", "beta",
            "main", "core", "official", "play", "new", "plus", "and", "the", "for", "with", "service",
            "services", "system", "ui", "gp", "dev", "fdroid", "foss", "oss", "ng", "x86", "debug",
            "samsung", "sec", "miui", "xiaomi", "oneplus", "oppo", "oplus", "huawei", "honor", "motorola",
            "lge", "sony", "htc", "asus", "realme", "vivo", "nothing", "lineageos", "cyanogenmod",
            "com", "org", "net", "www", "release", "stable", "nightly", "canary", "preview", "snapshot",
            "microsoft", "amazon", "adobe", "simple", "super", "easy", "best", "smart", "my", "go",
            "home", "launcher", "tools", "tool", "manager", "helper", "world", "open", "source",
            "player", "reader", "viewer", "editor", "studio", "version", "device", "phone"));

    private static final HashSet<String> TRAILING = new HashSet<String>(Arrays.asList(
            "app", "browser", "mobile", "for", "android", "pro", "lite", "beta", "desktop", "free",
            "official", "client", "premium", "plus", "hd"));

    void loadAliases(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String a = line.substring(0, t).toLowerCase(Locale.ROOT);
            String target = line.substring(t + 1).trim();
            if (!alias.containsKey(a)) alias.put(a, target);
        }
    }

    void loadPackages(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            String p = line.substring(0, t).toLowerCase(Locale.ROOT);
            String key = line.substring(t + 1).trim();
            if (p.endsWith("*")) {
                pkgPrefix.add(new String[]{p.substring(0, p.length() - 1), key});
            } else {
                pkgExact.put(p, key);
            }
        }
        Collections.sort(pkgPrefix, new Comparator<String[]>() {
            public int compare(String[] a, String[] b) {
                return b[0].length() - a[0].length();
            }
        });
    }

    void loadKeywords(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = r.readLine()) != null) {
            int t = line.indexOf('\t');
            if (t <= 0) continue;
            keywords.add(new String[]{strip(line.substring(0, t)), line.substring(t + 1).trim()});
        }
    }

    int aliasCount() { return alias.size(); }
    int packageRuleCount() { return pkgExact.size() + pkgPrefix.size(); }

    /** Nom de fichier (sans extension) de l'icône cible, ou null. */
    String resolve(String pkg, String label) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        String lbl = label == null ? "" : label;

        // 1. table paquet -> icône
        String k = pkgExact.get(p);
        if (k == null) {
            for (int i = 0; i < pkgPrefix.size(); i++) {
                if (p.startsWith(pkgPrefix.get(i)[0])) { k = pkgPrefix.get(i)[1]; break; }
            }
        }
        if (k != null) {
            String t = alias.get(k);
            if (t != null) return t;
        }

        // 2. paquet utilisé comme alias
        String t = alias.get(p);
        if (t != null) return t;

        // 3. libellé complet
        ArrayList<String> tokens = tokens(strip(lbl));
        for (String c : labelCandidates(tokens)) {
            t = alias.get(c);
            if (t != null) return t;
        }

        // 4. segments du paquet, du plus spécifique au plus général
        String[] segs = p.split("\\.");
        for (int i = segs.length - 1; i >= 1; i--) {
            String s = segs[i];
            if (s.length() < 3 || STOP.contains(s)) continue;
            t = alias.get(s);
            if (t != null) return t;
            String dashed = s.replace('_', '-');
            t = alias.get(dashed);
            if (t != null) return t;
        }

        // 5. mots-clés (libellé, puis segments du paquet)
        ArrayList<String> pkgTokens = new ArrayList<String>();
        for (int i = 1; i < segs.length; i++) {
            pkgTokens.addAll(tokens(segs[i]));
        }
        String strippedLabel = strip(lbl);
        for (int i = 0; i < keywords.size(); i++) {
            String kw = keywords.get(i)[0];
            boolean hit = false;
            if (kw.indexOf(' ') >= 0) {
                hit = strippedLabel.contains(kw);
            } else {
                for (int j = 0; j < tokens.size() && !hit; j++) {
                    String tok = tokens.get(j);
                    hit = tok.equals(kw) || (kw.length() >= 5 && tok.startsWith(kw));
                }
                for (int j = 0; j < pkgTokens.size() && !hit; j++) {
                    hit = pkgTokens.get(j).equals(kw) && kw.length() >= 4;
                }
            }
            if (hit) {
                t = alias.get(keywords.get(i)[1]);
                if (t != null) return t;
            }
        }

        // 6. chaque mot du libellé
        for (int i = 0; i < tokens.size(); i++) {
            String tok = tokens.get(i);
            if (tok.length() < 4 || STOP.contains(tok)) continue;
            t = alias.get(tok);
            if (t != null) return t;
        }
        return null;
    }

    private static ArrayList<String> labelCandidates(ArrayList<String> tokens) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (tokens.isEmpty()) return new ArrayList<String>();
        out.add(join(tokens, "-"));
        out.add(join(tokens, ""));
        out.add(join(tokens, "_"));
        ArrayList<String> trimmed = new ArrayList<String>(tokens);
        while (trimmed.size() > 1 && TRAILING.contains(trimmed.get(trimmed.size() - 1))) {
            trimmed.remove(trimmed.size() - 1);
            out.add(join(trimmed, "-"));
            out.add(join(trimmed, ""));
        }
        return new ArrayList<String>(out);
    }

    private static String join(ArrayList<String> parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    static String strip(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).trim();
    }

    private static ArrayList<String> tokens(String s) {
        ArrayList<String> out = new ArrayList<String>();
        String[] parts = s.split("[^a-z0-9]+");
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].length() > 0) out.add(parts[i]);
        }
        return out;
    }
}
