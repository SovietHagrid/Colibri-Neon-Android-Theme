package com.republiquehagridienne.colibri;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Launcher République Hagridienne, comportement inspiré de One UI :
 * pages d'accueil horizontales (icônes + widgets glissables), tiroir d'applications paginé,
 * dock, balayage vers le haut, mode édition par appui long.
 */
public class HomeActivity extends Activity implements Builtins.Host {
    private static final int DOCK_MAX = 4;
    private static final int MAX_PAGES = 8;
    private static final int HOST_ID = 4242;
    private static final int REQ_BIND = 101;
    private static final int REQ_CONFIG = 102;
    private static final int REQ_WALL = 103;
    private static final int REQ_SHORTCUT = 104;
    private NeonBackground bg;
    private int homeCols = 4;
    private boolean desk;
    private int[] remapFrom; // ancienne grille du bureau {colonnes, rangées} à convertir au démarrage

    private Prefs prefs;
    private IconProvider icons;
    private Shortcuts shortcuts;
    private final java.util.HashMap<String, Bitmap> scIcons = new java.util.HashMap<String, Bitmap>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private AppWidgetManager widgetManager;
    private AppWidgetHost widgetHost;

    // vues
    private FrameLayout root;
    private LinearLayout homeLayer;
    private PagerView homePager;
    private PageDots homeDots;
    private LinearLayout dockRow;
    private LinearLayout drawer;
    private PagerView appPager;
    private PageDots drawerDots;
    private EditText search;
    private TextView drawerCount;
    private FrameLayout dragLayer;
    private LinearLayout dragBar;
    private TextView zoneRemove, zoneUninstall;

    // données
    private ArrayList<AppEntry> allApps = new ArrayList<AppEntry>();
    private final HashMap<String, AppEntry> byId = new HashMap<String, AppEntry>();
    private final ArrayList<AppEntry> shown = new ArrayList<AppEntry>();
    private final ArrayList<CellLayout> cellLayouts = new ArrayList<CellLayout>();
    private final ArrayList<Builtins.Updatable> updatables = new ArrayList<Builtins.Updatable>();
    private ArrayList<HomeItem> items = new ArrayList<HomeItem>();
    private boolean appsLoaded;
    private int homeRows = 6;

    // état de l'interface
    private boolean drawerOpen;
    private boolean drawerDirty = true;
    private int insetTop, insetBottom;
    private int drawerIconPx, homeIconPx;
    private GestureDetector homeDetector, drawerDetector;
    private BroadcastReceiver pkgReceiver;

    // glisser-déposer
    private boolean dragging, dragMoved;
    private HomeItem dragItem;
    private View dragGhostSource;
    private ImageView ghost;
    private float lastRawX, lastRawY, dragStartX, dragStartY;
    private int edgeDir;
    private boolean dropValid;
    private int dropPage, dropX, dropY;
    private int hoverZone;

    private float gDownX, gDownY;
    private boolean gMoved;

    // dossiers
    private ArrayList<Folder> folders = new ArrayList<Folder>();
    private Dialog folderDialog;
    private HomeItem dropMerge;
    private int folderSeq;

    static final class Folder {
        String id, name;
        int color = Theme.GOLD;
        final ArrayList<String> apps = new ArrayList<String>();

        Folder(String id, String name) {
            this.id = id;
            this.name = name;
        }

        static String clean(String n) {
            return n.replace('\t', ' ').replace('\n', ' ').trim();
        }

        String serialize() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < apps.size(); i++) {
                if (i > 0) sb.append(';');
                sb.append(apps.get(i));
            }
            return id + "\t" + clean(name) + "\t" + sb + "\t" + String.format("#%06X", color & 0xFFFFFF);
        }

        static ArrayList<Folder> parseAll(String raw) {
            ArrayList<Folder> out = new ArrayList<Folder>();
            if (raw == null || raw.length() == 0) return out;
            String[] lines = raw.split("\n");
            for (int i = 0; i < lines.length; i++) {
                String[] p = lines[i].split("\t", 4);
                if (p.length < 3 || p[0].length() == 0) continue;
                Folder f = new Folder(p[0], p[1]);
                if (p.length >= 4) {
                    try { f.color = 0xFF000000 | (Integer.parseInt(p[3].replace("#", ""), 16) & 0xFFFFFF); }
                    catch (NumberFormatException ignored) { }
                }
                String[] a = p[2].split(";");
                for (int j = 0; j < a.length; j++) if (a[j].length() > 0 && !f.apps.contains(a[j])) f.apps.add(a[j]);
                out.add(f);
            }
            return out;
        }
    }

    // ajout de widget
    private int pendingWidgetId = -1;
    private AppWidgetProviderInfo pendingInfo;

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.init(this);
        prefs = new Prefs(this);
        icons = new IconProvider(this);
        shortcuts = new Shortcuts(this);
        icons.setPrefs(prefs);
        widgetManager = AppWidgetManager.getInstance(this);
        widgetHost = new AppWidgetHost(this, HOST_ID);
        getWindow().setStatusBarColor(0x00000000);
        getWindow().setNavigationBarColor(0x00000000);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int mode = prefs.deskMode();
        desk = mode == 1 || (mode == 2 && getResources().getConfiguration().smallestScreenWidthDp >= 600);
        prefs.setDesk(desk);
        setRequestedOrientation(desk ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        if (desk) {
            // grille du bureau : calculée pour le paysage, quelle que soit l'orientation actuelle
            int wl = Math.max(dm.widthPixels, dm.heightPixels), hl = Math.min(dm.widthPixels, dm.heightPixels);
            // grille plus fine (cellules d'environ 80 × 84 dp) : une icône n'occupe plus une énorme case
            int newC = Math.max(6, Math.min(20, wl / dp(80)));
            int newR = Math.max(3, Math.min(10, (hl - dp(60)) / dp(84)));
            if (prefs.deskGrid() < 5) {
                int oc = prefs.homeCols(), orr = prefs.homeRows();
                if (oc > 0 && orr > 0 && prefs.homeInitialised()) {
                    if (newC >= oc && newR >= orr && (newC != oc || newR != orr)) {
                        remapFrom = new int[]{oc, orr};
                        prefs.setHomeCols(newC);
                        prefs.setHomeRows(newR);
                    }
                } else {
                    prefs.setHomeCols(newC);
                    prefs.setHomeRows(newR);
                }
                prefs.setDeskGrid(5);
            }
            if (prefs.homeCols() == 0) prefs.setHomeCols(newC);
            if (prefs.homeRows() == 0) prefs.setHomeRows(newR);
            homeCols = prefs.homeCols();
            homeRows = prefs.homeRows();
            homeIconPx = dp(56);
        } else {
            if (prefs.homeRows() == 0) {
                int avail = dm.heightPixels - dp(200);
                prefs.setHomeRows(Math.max(4, Math.min(7, avail / dp(86))));
            }
            homeCols = 4;
            homeRows = prefs.homeRows();
            homeIconPx = Math.min(dp(60), Math.round((dm.widthPixels - dp(16)) / (float) homeCols * 0.64f));
        }

        homeDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null || dragging) return false;
                float dy = e1.getY() - e2.getY();
                float dx = Math.abs(e1.getX() - e2.getX());
                if (dy > dp(70) && dy > dx * 1.2f && vy < -500) {
                    if (desk) showStartMenu(false); else openDrawer(false);
                    return true;
                }
                return false;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (dragging || drawerOpen) return;
                onEmptyLongPress(e.getRawX(), e.getRawY());
            }
        });
        drawerDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dy = e2.getY() - e1.getY();
                float dx = Math.abs(e2.getX() - e1.getX());
                if (dy > dp(90) && dy > dx * 1.5f && vy > 700) {
                    closeDrawer(true);
                    return true;
                }
                return false;
            }
        });

        folders = Folder.parseAll(prefs.foldersRaw());
        if (!prefs.homeInitialised()) initHomeDefaults();
        else items = HomeItem.parseAll(prefs.homeItemsRaw());
        if (remapFrom != null) remapDeskItems(remapFrom[0], remapFrom[1]);
        if (desk && !prefs.deskSized()) shrinkDeskBuiltins();
        buildUi();
        rebuildHome();
        loadApps();
        registerPkgReceiver();
    }

    @Override
    protected void onStart() {
        super.onStart();
        try { widgetHost.startListening(); } catch (RuntimeException ignored) { }
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { widgetHost.stopListening(); } catch (RuntimeException ignored) { }
    }

    /** Écoute les installations / désinstallations tant que le launcher est en vie (même en arrière-plan). */
    private void registerPkgReceiver() {
        if (pkgReceiver != null) return;
        pkgReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                ui.removeCallbacks(reload);
                ui.postDelayed(reload, 500);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addAction(Intent.ACTION_PACKAGE_REPLACED);
        f.addDataScheme("package");
        registerReceiver(pkgReceiver, f);
    }

    /** Filet de sécurité au retour sur l'accueil : recharge si le nombre d'applications a changé. */
    private void checkAppsChanged() {
        if (!appsLoaded) return;
        pool.execute(new Runnable() {
            public void run() {
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                int n = 0;
                try {
                    List<ResolveInfo> ris = getPackageManager().queryIntentActivities(main, 0);
                    for (int i = 0; i < ris.size(); i++) {
                        ActivityInfo ai = ris.get(i).activityInfo;
                        if (ai != null && !ai.packageName.equals(getPackageName())) n++;
                    }
                } catch (RuntimeException ex) { return; }
                final int count = n;
                ui.post(new Runnable() {
                    public void run() {
                        if (count != allApps.size()) {
                            ui.removeCallbacks(reload);
                            ui.postDelayed(reload, 300);
                        }
                    }
                });
            }
        });
    }


    @Override
    protected void onResume() {
        super.onResume();
        checkAppsChanged();
        checkUpdates(false);
        processPendingShortcuts();
        ui.removeCallbacks(tick);
        tick.run();
        if (prefs.weatherAuto()) refreshLocation(false);
    }

    private static final int REQ_LOCATION = 77;
    private static final int REQ_NOTIF = 78;
    private String pendingTag, pendingUrl;

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_NOTIF) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED && pendingTag != null) {
                UpdateChecker.notifyUpdate(this, pendingTag, pendingUrl);
            } else if (pendingTag != null) {
                toast("Nouvelle version " + pendingTag + " : voir les releases GitHub");
            }
            return;
        }
        if (code != REQ_LOCATION) return;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            refreshLocation(true);
        } else {
            prefs.setWeatherAuto(false);
            toast("Localisation refusée : ville manuelle");
        }
    }

    // ------------------------------------------------------------------ mises à jour (GitHub Releases)

    /** Vérifie la dernière publication GitHub (au plus une fois par jour, sauf demande manuelle). */
    private void checkUpdates(final boolean manual) {
        long now = System.currentTimeMillis();
        if (!manual && (!prefs.updCheck() || now - prefs.updTime() < 24L * 3600 * 1000)) return;
        prefs.setUpdTime(now);
        if (manual) toast("Vérification…");
        UpdateChecker.check(getApplicationContext(), ui, new UpdateChecker.Callback() {
            public void onResult(String tag, String url, boolean newer) {
                if (tag == null) {
                    if (manual) toast("Impossible de vérifier (hors ligne ?)");
                } else if (!newer) {
                    if (manual) toast("Colibri Neon est à jour (" + UpdateChecker.currentVersion(HomeActivity.this) + ")");
                } else if (manual || !tag.equals(prefs.updNotified())) {
                    announceUpdate(tag, url, manual);
                }
            }
        });
    }

    private void announceUpdate(String tag, String url, boolean manual) {
        prefs.setUpdNotified(tag);
        pendingTag = tag;
        pendingUrl = url;
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            if (!prefs.updAsked() || manual) {
                prefs.setUpdAsked(true);
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
            } else {
                toast("Nouvelle version " + tag + " : voir les releases GitHub");
            }
            return;
        }
        UpdateChecker.notifyUpdate(this, tag, url);
    }

    /** Active la météo par position : demande la permission si besoin. */
    private boolean enableAutoLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            prefs.setWeatherAuto(true);
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return true;
        }
        prefs.setWeatherAuto(true);
        refreshLocation(true);
        return true;
    }

    private void applyLocation(final android.location.Location loc) {
        final String lat = String.format(Locale.US, "%.2f", loc.getLatitude());
        final String lon = String.format(Locale.US, "%.2f", loc.getLongitude());
        prefs.setWeatherLocTime(System.currentTimeMillis());
        if (lat.equals(prefs.weatherLat()) && lon.equals(prefs.weatherLon())
                && !"Ma position".equals(prefs.weatherName())) return;
        final double la = loc.getLatitude(), lo = loc.getLongitude();
        pool.execute(new Runnable() {
            public void run() {
                String name = "Ma position";
                try {
                    if (android.location.Geocoder.isPresent()) {
                        List<android.location.Address> l = new android.location.Geocoder(HomeActivity.this,
                                Locale.getDefault()).getFromLocation(la, lo, 1);
                        if (l != null && !l.isEmpty()) {
                            android.location.Address ad = l.get(0);
                            String c = ad.getLocality();
                            if (c == null) c = ad.getSubAdminArea();
                            if (c != null && c.length() > 0) name = c;
                        }
                    }
                } catch (Exception ignored) { }
                final String fn = name;
                ui.post(new Runnable() {
                    public void run() {
                        if (!prefs.weatherAuto()) return;
                        prefs.setWeatherPlace(fn, lat, lon);
                        for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
                    }
                });
            }
        });
    }

    /** Lit la position approximative (au plus toutes les 10 min, sauf si forcé). */
    private void refreshLocation(boolean force) {
        if (!prefs.weatherAuto()) return;
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return;
        long now = System.currentTimeMillis();
        if (!force && now - prefs.weatherLocTime() < 10L * 60 * 1000) return;
        final android.location.LocationManager lm =
                (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        try {
            android.location.Location best = null;
            String[] provs = {android.location.LocationManager.NETWORK_PROVIDER,
                    android.location.LocationManager.PASSIVE_PROVIDER};
            for (int i = 0; i < provs.length; i++) {
                android.location.Location l = null;
                try { l = lm.getLastKnownLocation(provs[i]); } catch (IllegalArgumentException ignored) { }
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            if (best != null && now - best.getTime() < 30L * 60 * 1000) {
                applyLocation(best);
                return;
            }
            if (best != null) applyLocation(best);
            if (lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)) {
                lm.requestSingleUpdate(android.location.LocationManager.NETWORK_PROVIDER,
                        new android.location.LocationListener() {
                            public void onLocationChanged(android.location.Location l) {
                                if (l != null) applyLocation(l);
                            }
                            public void onStatusChanged(String p, int s, Bundle b) { }
                            public void onProviderEnabled(String p) { }
                            public void onProviderDisabled(String p) { }
                        }, Looper.getMainLooper());
            } else if (best == null) {
                toast("Active la localisation de l'appareil");
            }
        } catch (SecurityException ignored) { }
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        if (dragging) endDrag(lastRawX, lastRawY, true);
    }

    @Override
    protected void onDestroy() {
        if (pkgReceiver != null) {
            try { unregisterReceiver(pkgReceiver); } catch (RuntimeException ignored) { }
            pkgReceiver = null;
        }
        super.onDestroy();
        pool.shutdownNow();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (dragging) endDrag(lastRawX, lastRawY, true);
        closeStartMenu();
        if (drawerOpen) closeDrawer(true);
        else homePager.setCurrentPage(0, true);
        processPendingShortcuts();
    }

    @Override
    public void onBackPressed() {
        if (startOpen) closeStartMenu();
        else if (dragging) endDrag(lastRawX, lastRawY, true);
        else if (drawerOpen) closeDrawer(true);
        else homePager.setCurrentPage(0, true);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        lastRawX = ev.getRawX();
        lastRawY = ev.getRawY();
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            gDownX = lastRawX;
            gDownY = lastRawY;
            gMoved = false;
        } else if (act == MotionEvent.ACTION_MOVE && !gMoved && !dragging) {
            float gx = lastRawX - gDownX, gy = lastRawY - gDownY;
            float sl = ViewConfiguration.get(this).getScaledTouchSlop();
            if (gx * gx + gy * gy > sl * sl) gMoved = true;
        }
        if (dragging) {
            handleDragTouch(ev);
            return true;
        }
        if (drawerOpen) drawerDetector.onTouchEvent(ev);
        else homeDetector.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    private final Runnable reload = new Runnable() {
        public void run() { loadApps(); }
    };

    private final Runnable tick = new Runnable() {
        public void run() {
            for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            if (desk) updateTray();
            long now = System.currentTimeMillis();
            ui.postDelayed(this, 60000 - (now % 60000) + 50);
        }
    };

    // ------------------------------------------------------------------ Builtins.Host

    public void openSearch() {
        if (desk) showStartMenu(true); else openDrawer(true);
    }

    public void showWeatherDetails() {
        String raw = prefs.weatherCache();
        if (raw == null) {
            toast("Météo en cours de chargement…");
            for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            return;
        }
        final org.json.JSONObject o;
        try {
            o = new org.json.JSONObject(raw);
        } catch (org.json.JSONException ex) {
            toast("Météo indisponible");
            return;
        }
        final boolean imp = prefs.weatherImperial();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        try {
            org.json.JSONObject cur = o.getJSONObject("current");
            org.json.JSONObject day = o.optJSONObject("daily");
            int code = cur.getInt("weather_code");

            // --- en-tête
            box.addView(text(prefs.weatherName().toUpperCase(Locale.getDefault()), Theme.orbitron, 13, Theme.GOLD));
            LinearLayout head = new LinearLayout(this);
            head.setGravity(Gravity.CENTER_VERTICAL);
            TextView big = text(WeatherView.deg(cur.getDouble("temperature_2m"), imp), Theme.vt323, 72, Theme.CYAN);
            big.setShadowLayer(1f, dp(3), dp(3), Theme.PINK);
            head.addView(big, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            WeatherView.Glyph g = new WeatherView.Glyph(this);
            g.setCode(code);
            head.addView(g, new LinearLayout.LayoutParams(dp(64), dp(64)));
            box.addView(head, rowParams(4));
            box.addView(text(WeatherView.describe(code), Theme.vt323, 26, Theme.TEXT));

            // --- maintenant
            box.addView(weatherSection("MAINTENANT"), rowParams(16));
            box.addView(statRow("Ressenti", WeatherView.deg(cur.getDouble("apparent_temperature"), imp)), rowParams(6));
            box.addView(statRow("Vent", WeatherView.speed(cur.getDouble("wind_speed_10m"), imp) + " "
                    + WeatherView.compass(cur.optDouble("wind_direction_10m", 0))), rowParams(2));
            box.addView(statRow("Rafales", WeatherView.speed(cur.optDouble("wind_gusts_10m", 0), imp)), rowParams(2));
            box.addView(statRow("Humidité", Math.round(cur.getDouble("relative_humidity_2m")) + " %"), rowParams(2));
            box.addView(statRow("Pression", WeatherView.pressure(cur.optDouble("pressure_msl", 0), imp)), rowParams(2));
            if (cur.has("cloud_cover")) {
                box.addView(statRow("Nuages", Math.round(cur.getDouble("cloud_cover")) + " %"), rowParams(2));
            }
            if (cur.has("precipitation")) {
                double mm = cur.getDouble("precipitation");
                box.addView(statRow("Précipitations", imp ? String.format(Locale.US, "%.2f po", mm * 0.03937)
                        : String.format(Locale.US, "%.1f mm", mm)), rowParams(2));
            }

            // --- aujourd'hui
            if (day != null && day.optJSONArray("time") != null) {
                box.addView(weatherSection("AUJOURD'HUI"), rowParams(16));
                String sr = day.optJSONArray("sunrise") != null ? day.getJSONArray("sunrise").optString(0, "") : "";
                String ss = day.optJSONArray("sunset") != null ? day.getJSONArray("sunset").optString(0, "") : "";
                if (sr.length() >= 16) box.addView(statRow("Lever du soleil", sr.substring(11, 16)), rowParams(6));
                if (ss.length() >= 16) box.addView(statRow("Coucher du soleil", ss.substring(11, 16)), rowParams(2));
                if (day.optJSONArray("uv_index_max") != null) {
                    box.addView(statRow("Indice UV max", String.format(Locale.US, "%.1f", day.getJSONArray("uv_index_max").optDouble(0))), rowParams(2));
                }
                if (day.optJSONArray("precipitation_probability_max") != null) {
                    box.addView(statRow("Risque de pluie", Math.round(day.getJSONArray("precipitation_probability_max").optDouble(0)) + " %"), rowParams(2));
                }
                if (day.optJSONArray("precipitation_sum") != null) {
                    double mm = day.getJSONArray("precipitation_sum").optDouble(0);
                    box.addView(statRow("Cumul prévu", imp ? String.format(Locale.US, "%.2f po", mm * 0.03937)
                            : String.format(Locale.US, "%.1f mm", mm)), rowParams(2));
                }
                if (day.optJSONArray("wind_speed_10m_max") != null) {
                    box.addView(statRow("Vent max", WeatherView.speed(day.getJSONArray("wind_speed_10m_max").optDouble(0), imp)), rowParams(2));
                }
            }

            // --- prochaines heures
            org.json.JSONObject hr = o.optJSONObject("hourly");
            if (hr != null && hr.optJSONArray("time") != null) {
                org.json.JSONArray ht = hr.getJSONArray("time");
                org.json.JSONArray hc = hr.optJSONArray("weather_code");
                org.json.JSONArray hT = hr.optJSONArray("temperature_2m");
                org.json.JSONArray hp = hr.optJSONArray("precipitation_probability");
                String now = cur.optString("time", "");
                String from = now.length() >= 13 ? now.substring(0, 13) + ":00" : "";
                int start = 0;
                for (int i = 0; i < ht.length(); i++) {
                    if (ht.getString(i).compareTo(from) >= 0) { start = i; break; }
                }
                box.addView(weatherSection("PROCHAINES HEURES"), rowParams(16));
                LinearLayout hrow = new LinearLayout(this);
                for (int i = start; i < Math.min(ht.length(), start + 24); i++) {
                    LinearLayout cellv = new LinearLayout(this);
                    cellv.setOrientation(LinearLayout.VERTICAL);
                    cellv.setGravity(Gravity.CENTER_HORIZONTAL);
                    String t = ht.getString(i);
                    TextView hl = text(t.length() >= 13 ? t.substring(11, 13) + " h" : "", Theme.orbitron, 10, Theme.TEXT);
                    hl.setGravity(Gravity.CENTER_HORIZONTAL);
                    cellv.addView(hl);
                    WeatherView.Glyph hg = new WeatherView.Glyph(this);
                    if (hc != null) hg.setCode(hc.optInt(i, 3));
                    LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(30), dp(30));
                    gp.topMargin = dp(4);
                    cellv.addView(hg, gp);
                    if (hT != null) {
                        TextView tt = text(WeatherView.deg(hT.optDouble(i), imp), Theme.vt323, 22, Theme.CYAN);
                        tt.setGravity(Gravity.CENTER_HORIZONTAL);
                        cellv.addView(tt);
                    }
                    int pop = hp != null ? (int) Math.round(hp.optDouble(i, 0)) : 0;
                    TextView pv = text(pop > 0 ? pop + "%" : " ", Theme.vt323, 16, 0xFF5AA0FF);
                    pv.setGravity(Gravity.CENTER_HORIZONTAL);
                    cellv.addView(pv);
                    hrow.addView(cellv, new LinearLayout.LayoutParams(dp(54), ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
                hs.setHorizontalScrollBarEnabled(false);
                hs.addView(hrow);
                box.addView(hs, rowParams(8));
            }

            // --- 7 jours
            if (day != null && day.optJSONArray("time") != null) {
                org.json.JSONArray dt = day.getJSONArray("time");
                org.json.JSONArray dc = day.optJSONArray("weather_code");
                org.json.JSONArray dh = day.optJSONArray("temperature_2m_max");
                org.json.JSONArray dl = day.optJSONArray("temperature_2m_min");
                org.json.JSONArray dp2 = day.optJSONArray("precipitation_probability_max");
                box.addView(weatherSection("7 JOURS"), rowParams(16));
                java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
                java.text.SimpleDateFormat outf = new java.text.SimpleDateFormat("EEE", Locale.getDefault());
                for (int i = 0; i < dt.length(); i++) {
                    LinearLayout r = new LinearLayout(this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    String nm;
                    try {
                        nm = i == 0 ? "AUJ." : outf.format(in.parse(dt.getString(i))).replace(".", "").toUpperCase(Locale.getDefault());
                    } catch (java.text.ParseException pe) {
                        nm = "";
                    }
                    r.addView(text(nm, Theme.orbitron, 11, Theme.TEXT), new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
                    WeatherView.Glyph dg = new WeatherView.Glyph(this);
                    if (dc != null) dg.setCode(dc.optInt(i, 3));
                    r.addView(dg, new LinearLayout.LayoutParams(dp(28), dp(28)));
                    int pp = dp2 != null ? (int) Math.round(dp2.optDouble(i, 0)) : 0;
                    TextView pt = text(pp > 0 ? pp + "%" : "", Theme.vt323, 20, 0xFF5AA0FF);
                    pt.setGravity(Gravity.CENTER);
                    r.addView(pt, new LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT));
                    TextView tt = text((dh != null ? WeatherView.deg(dh.optDouble(i), imp) : "") + " / "
                            + (dl != null ? WeatherView.deg(dl.optDouble(i), imp) : ""), Theme.vt323, 24, Theme.CYAN);
                    tt.setGravity(Gravity.END);
                    r.addView(tt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    box.addView(r, rowParams(i == 0 ? 6 : 2));
                }
            }
        } catch (org.json.JSONException ex) {
            box.addView(text("Données incomplètes, essaie d'actualiser.", Theme.vt323, 22, Theme.PINK), rowParams(12));
        }

        box.addView(text("Mis à jour à " + new java.text.SimpleDateFormat("HH:mm", Locale.getDefault())
                .format(new java.util.Date(prefs.weatherTime())) + " · Open-Meteo", Theme.vt323, 16, Theme.DIM), rowParams(14));

        LinearLayout btns = new LinearLayout(this);
        TextView bSet = menuButton("Réglages");
        bSet.setGravity(Gravity.CENTER);
        bSet.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); pickWeatherCity(); }
        });
        TextView bRef = menuButton("Actualiser");
        bRef.setGravity(Gravity.CENTER);
        bRef.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                prefs.forceWeatherRefresh();
                WeatherView.resetFail();
                toast("Actualisation…");
                for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = dp(8);
        btns.addView(bSet, b1);
        btns.addView(bRef, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btns, rowParams(12));
        TextView bClose = menuButton("Fermer");
        bClose.setGravity(Gravity.CENTER);
        bClose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        box.addView(bClose, rowParams(10));
        d.show();
        sizeDialog(d, (int) (getResources().getDisplayMetrics().heightPixels * 0.9f));
    }

    private TextView weatherSection(String t) {
        return text("★ " + t, Theme.pixel, 9, Theme.PINK);
    }

    private LinearLayout statRow(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(text(label, Theme.vt323, 22, Theme.DIM), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = text(value, Theme.vt323, 24, Theme.TEXT);
        v.setGravity(Gravity.END);
        r.addView(v);
        return r;
    }

    public void pickWeatherCity() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        box.addView(text("★ MÉTÉO", Theme.pixel, 10, Theme.GOLD));
        final TextView tUnits = toggle("IMPÉRIAL", "MÉTRIQUE", prefs.weatherImperial());
        tUnits.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setWeatherImperial(!prefs.weatherImperial());
                ((TextView) v).setText(prefs.weatherImperial() ? "IMPÉRIAL" : "MÉTRIQUE");
                for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            }
        });
        box.addView(settingRow("Unités", tUnits), rowParams(12));
        final TextView tAdv = toggle("OUI", "NON", prefs.weatherAdvanced());
        tAdv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setWeatherAdvanced(!prefs.weatherAdvanced());
                ((TextView) v).setText(prefs.weatherAdvanced() ? "OUI" : "NON");
                for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            }
        });
        box.addView(settingRow("Mode avancé", tAdv), rowParams(10));
        final TextView tAuto = toggle("AUTO", "MANUELLE", prefs.weatherAuto());
        tAuto.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (prefs.weatherAuto()) {
                    prefs.setWeatherAuto(false);
                } else {
                    enableAutoLocation();
                }
                ((TextView) v).setText(prefs.weatherAuto() ? "AUTO" : "MANUELLE");
                for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            }
        });
        box.addView(settingRow("Position", tAuto), rowParams(10));
        final EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint("> nom de la ville…");
        q.setHintTextColor(Theme.DIM);
        q.setTextColor(Theme.CYAN);
        q.setTypeface(Theme.vt323);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        q.setPadding(dp(10), dp(6), dp(13), dp(9));
        box.addView(q, rowParams(14));
        final TextView msg = text("", Theme.vt323, 20, Theme.DIM);
        box.addView(msg, rowParams(8));
        final ArrayList<String[]> res = new ArrayList<String[]>();
        final ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Theme.withAlpha(Theme.CYAN, 60)));
        lv.setDividerHeight(dp(1));
        lv.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return res.size(); }
            public Object getItem(int i) { return res.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View convert, ViewGroup parent) {
                TextView t = text(res.get(pos)[3], Theme.vt323, 24, Theme.TEXT);
                t.setPadding(dp(4), dp(10), dp(4), dp(10));
                return t;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                String[] r = res.get(pos);
                prefs.setWeatherAuto(false);
                prefs.setWeatherCity(r[0], r[1], r[2]);
                d.dismiss();
                for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
            }
        });
        box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                final String name = q.getText().toString().trim();
                if (name.length() == 0) return true;
                msg.setText("Recherche…");
                pool.execute(new Runnable() {
                    public void run() {
                        final ArrayList<String[]> found = new ArrayList<String[]>();
                        String err = null;
                        try {
                            String body = WeatherView.Http.get(
                                    "https://geocoding-api.open-meteo.com/v1/search?count=6&language=fr&name="
                                            + Uri.encode(name));
                            org.json.JSONObject o = new org.json.JSONObject(body);
                            org.json.JSONArray a = o.optJSONArray("results");
                            for (int i = 0; a != null && i < a.length(); i++) {
                                org.json.JSONObject c = a.getJSONObject(i);
                                String nm = c.getString("name");
                                String adm = c.optString("admin1", "");
                                String ctry = c.optString("country", "");
                                String label = nm + (adm.length() > 0 ? ", " + adm : "")
                                        + (ctry.length() > 0 ? " (" + ctry + ")" : "");
                                found.add(new String[]{nm, String.valueOf(c.getDouble("latitude")),
                                        String.valueOf(c.getDouble("longitude")), label});
                            }
                        } catch (Exception ex) {
                            err = "Connexion impossible";
                        }
                        final String fe = err;
                        ui.post(new Runnable() {
                            public void run() {
                                res.clear();
                                res.addAll(found);
                                ad.notifyDataSetChanged();
                                msg.setText(fe != null ? fe : (found.isEmpty() ? "Aucun résultat" : ""));
                            }
                        });
                    }
                });
                return true;
            }
        });
        d.show();
        sizeDialog(d, 0);
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    public int appCount() { return visibleApps().size(); }

    public Bitmap star() { return icons.asset("start-here"); }

    // ------------------------------------------------------------------ helpers de vues

    private int dp(float v) { return Theme.dp(this, v); }

    private TextView text(String s, android.graphics.Typeface tf, float sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(tf);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    private TextView menuButton(String label) {
        TextView t = text(label, Theme.vt323, 24, Theme.TEXT);
        t.setBackground(Theme.button(this, Theme.CYAN));
        t.setPadding(dp(14), dp(10), dp(17), dp(13));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setClickable(true);
        return t;
    }

    private LinearLayout.LayoutParams rowParams(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(topDp), dp(3), 0);
        return lp;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ------------------------------------------------------------------ construction de l'interface

    private void buildUi() {
        root = new FrameLayout(this);
        bg = new NeonBackground(this);
        root.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bg.setAnimated(prefs.wallAnim());
        applyWallpaper();
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
                applyInsets();
                return insets;
            }
        });
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            public void onGlobalLayout() {
                if (drawerDirty && appPager != null && appPager.getHeight() > 0) {
                    drawerDirty = false;
                    ui.post(new Runnable() { public void run() { rebuildDrawer(); } });
                }
            }
        });

        // ---- accueil : pages + points + dock
        homeLayer = new LinearLayout(this);
        homeLayer.setOrientation(LinearLayout.VERTICAL);

        homePager = new PagerView(this);
        homeDots = new PageDots(this);
        homePager.setListener(new PagerView.Listener() {
            public void onScroll(float position) { homeDots.setPosition(position); }
            public void onPageSelected(int page) { if (desk) refreshDeskPages(); }
        });
        homeLayer.addView(homePager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (!desk) {
        homeLayer.addView(homeDots, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));

        LinearLayout dock = new LinearLayout(this);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackground(Theme.panel(this, Theme.PANEL, Theme.CYAN, Theme.PINK, 4));
        dock.setPadding(dp(12), dp(12), dp(16), dp(16));

        dockRow = new LinearLayout(this);
        dockRow.setGravity(Gravity.CENTER);
        dock.addView(dockRow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams dkp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dkp.setMargins(dp(12), 0, dp(12), 0);
        homeLayer.addView(dock, dkp);
        } else {
            LinearLayout.LayoutParams tbp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tbp.setMargins(dp(10), dp(6), dp(10), 0);
            homeLayer.addView(buildTaskbar(), tbp);
        }

        root.addView(homeLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- tiroir d'applications (pages horizontales)
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackgroundColor(Theme.withAlpha(Theme.BG, 0xF2));
        drawer.setClickable(true);
        drawer.setVisibility(View.INVISIBLE);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("> rechercher…");
        search.setHintTextColor(Theme.DIM);
        search.setTextColor(Theme.CYAN);
        search.setTypeface(Theme.vt323);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        search.setPadding(dp(12), dp(8), dp(15), dp(11));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { filter(true); }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                runSearchAction();
                return true;
            }
        });
        header.addView(search, new LinearLayout.LayoutParams(0, dp(54), 1f));

        TextView close = text("X", Theme.pixel, 14, Theme.PINK);
        close.setGravity(Gravity.CENTER);
        close.setBackground(Theme.button(this, Theme.PINK));
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeDrawer(true); }
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(54), dp(54));
        cp.leftMargin = dp(12);
        header.addView(close, cp);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.rightMargin = dp(3);
        drawer.addView(header, hp);

        appPager = new PagerView(this);
        drawerDots = new PageDots(this);
        appPager.setListener(new PagerView.Listener() {
            public void onScroll(float position) { drawerDots.setPosition(position); }
            public void onPageSelected(int page) { }
        });
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        pp.topMargin = dp(10);
        drawer.addView(appPager, pp);
        drawer.addView(drawerDots, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        drawerCount = text("", Theme.vt323, 20, Theme.DIM);
        drawerCount.setGravity(Gravity.CENTER);
        drawer.addView(drawerCount, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(drawer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- couche de glisser-déposer
        dragLayer = new FrameLayout(this);
        dragBar = new LinearLayout(this);
        dragBar.setOrientation(LinearLayout.HORIZONTAL);
        dragBar.setVisibility(View.GONE);
        zoneRemove = text("RETIRER", Theme.pixel, 9, Theme.RED);
        zoneRemove.setGravity(Gravity.CENTER);
        zoneUninstall = text("DÉSINSTALLER", Theme.pixel, 9, Theme.PINK);
        zoneUninstall.setGravity(Gravity.CENTER);
        setZone(zoneRemove, Theme.RED, false);
        setZone(zoneUninstall, Theme.PINK, false);
        LinearLayout.LayoutParams z1 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        z1.setMargins(dp(16), 0, dp(8), 0);
        LinearLayout.LayoutParams z2 = new LinearLayout.LayoutParams(0, dp(52), 1f);
        z2.setMargins(dp(8), 0, dp(19), 0);
        dragBar.addView(zoneRemove, z1);
        dragBar.addView(zoneUninstall, z2);
        FrameLayout.LayoutParams dbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        dragLayer.addView(dragBar, dbp);
        root.addView(dragLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (desk) buildStartMenu();
        setContentView(root);
        applyInsets();
        refreshDockUi();
    }

    private void setZone(TextView z, int color, boolean hot) {
        z.setBackground(hot ? Theme.panel(this, color, Theme.TEXT, Theme.dark(color, 0.4f), 3)
                : Theme.panel(this, Theme.PANEL, color, Theme.dark(color, 0.45f), 3));
        z.setTextColor(hot ? Theme.BG : color);
    }

    private void applyInsets() {
        homeLayer.setPadding(0, insetTop + dp(8), 0, insetBottom + dp(10));
        drawer.setPadding(dp(14), insetTop + dp(10), dp(14), insetBottom + dp(6));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dragBar.getLayoutParams();
        lp.topMargin = insetTop + dp(8);
        dragBar.setLayoutParams(lp);
        drawerDirty = true;
    }

    private void refreshDockUi() { }

    // ------------------------------------------------------------------ mode bureau

    private LinearLayout deskPages;
    private TextView trayClock, trayDate, trayBattery;
    private FrameLayout startMenu;
    private LinearLayout startPanel, taskbar;
    private EditText startSearch;
    private ListView startList;
    private final ArrayList<AppEntry> startShown = new ArrayList<AppEntry>();
    private BaseAdapter startAdapter;
    private boolean startOpen;

    private View buildTaskbar() {
        taskbar = new LinearLayout(this);
        taskbar.setGravity(Gravity.CENTER_VERTICAL);
        taskbar.setBackground(Theme.panel(this, Theme.PANEL, Theme.CYAN, Theme.PINK, 4));
        taskbar.setPadding(dp(10), dp(6), dp(14), dp(10));

        ImageView start = new ImageView(this);
        start.setImageBitmap(icons.asset("start-here"));
        start.setBackground(Theme.cell(this));
        start.setPadding(dp(3), dp(3), dp(3), dp(3));
        start.setClickable(true);
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (startOpen) closeStartMenu(); else showStartMenu(false);
            }
        });
        taskbar.addView(start, new LinearLayout.LayoutParams(dp(52), dp(52)));

        View div = new View(this);
        div.setBackgroundColor(Theme.withAlpha(Theme.CYAN, 150));
        LinearLayout.LayoutParams dv = new LinearLayout.LayoutParams(dp(2), dp(36));
        dv.setMargins(dp(10), 0, dp(6), 0);
        taskbar.addView(div, dv);

        dockRow = new LinearLayout(this);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        taskbar.addView(dockRow, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        deskPages = new LinearLayout(this);
        deskPages.setGravity(Gravity.CENTER_VERTICAL);
        taskbar.addView(deskPages, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View div2 = new View(this);
        div2.setBackgroundColor(Theme.withAlpha(Theme.CYAN, 150));
        LinearLayout.LayoutParams dv2 = new LinearLayout.LayoutParams(dp(2), dp(36));
        dv2.setMargins(dp(12), 0, dp(12), 0);
        taskbar.addView(div2, dv2);

        // zone de notification : batterie, heure, date
        trayBattery = text("", Theme.vt323, 24, Theme.DIM);
        taskbar.addView(trayBattery, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockBox.setGravity(Gravity.END);
        trayClock = text("", Theme.vt323, 30, Theme.CYAN);
        trayClock.setShadowLayer(1f, dp(2), dp(2), Theme.PINK);
        trayDate = text("", Theme.orbitron, 9, Theme.TEXT);
        clockBox.addView(trayClock);
        clockBox.addView(trayDate);
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbp.leftMargin = dp(14);
        taskbar.addView(clockBox, cbp);
        updateTray();
        return taskbar;
    }

    private void updateTray() {
        if (trayClock == null) return;
        java.util.Date now = new java.util.Date();
        trayClock.setText(android.text.format.DateFormat.getTimeFormat(this).format(now));
        trayDate.setText(new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault())
                .format(now).replace(".", "").toUpperCase(Locale.getDefault()));
        Intent bi = null;
        try { bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); } catch (RuntimeException ignored) { }
        if (bi != null) {
            int lvl = bi.getIntExtra("level", -1), scale = bi.getIntExtra("scale", 100);
            int st = bi.getIntExtra("status", 0);
            boolean chg = st == 2 || st == 5;
            if (lvl >= 0 && scale > 0) {
                trayBattery.setText((lvl * 100 / scale) + "%" + (chg ? " +" : ""));
            }
        }
    }

    private void refreshDeskPages() {
        if (deskPages == null) return;
        deskPages.removeAllViews();
        int cur = homePager.getCurrentPage();
        for (int i = 0; i < cellLayouts.size(); i++) {
            final int idx = i;
            TextView t = text(String.valueOf(i + 1), Theme.pixel, 10, i == cur ? Theme.BG : Theme.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Theme.button(this, i == cur ? Theme.GOLD : Theme.CYAN));
            t.setClickable(true);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { homePager.setCurrentPage(idx, true); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
            lp.leftMargin = dp(6);
            deskPages.addView(t, lp);
        }
    }

    private void buildStartMenu() {
        startMenu = new FrameLayout(this);
        startMenu.setBackgroundColor(0x44000000);
        startMenu.setClickable(true);
        startMenu.setVisibility(View.GONE);
        startMenu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeStartMenu(); }
        });

        startPanel = new LinearLayout(this);
        startPanel.setOrientation(LinearLayout.VERTICAL);
        startPanel.setBackground(Theme.panel(this, Theme.PANEL, Theme.CYAN, Theme.PINK, 5));
        startPanel.setPadding(dp(14), dp(14), dp(19), dp(19));
        startPanel.setClickable(true);

        startSearch = new EditText(this);
        startSearch.setSingleLine(true);
        startSearch.setHint("> rechercher…");
        startSearch.setHintTextColor(Theme.DIM);
        startSearch.setTextColor(Theme.CYAN);
        startSearch.setTypeface(Theme.vt323);
        startSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        startSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        startSearch.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        startSearch.setPadding(dp(12), dp(8), dp(15), dp(11));
        startSearch.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { filterStart(); }
        });
        startSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                if (startShown.size() > 0) launch(startShown.get(0));
                return true;
            }
        });
        startPanel.addView(startSearch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        startList = new ListView(this);
        startList.setDivider(new ColorDrawable(Theme.withAlpha(Theme.CYAN, 50)));
        startList.setDividerHeight(dp(1));
        startList.setVerticalScrollBarEnabled(false);
        startList.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        startAdapter = new BaseAdapter() {
            public int getCount() { return startShown.size(); }
            public Object getItem(int i) { return startShown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View convert, ViewGroup parent) {
                final AppEntry e = startShown.get(pos);
                LinearLayout row = new LinearLayout(HomeActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(6), dp(6), dp(6), dp(6));
                ImageView iv = new ImageView(HomeActivity.this);
                bindIcon(iv, e);
                row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
                TextView t = text(e.label, Theme.vt323, 25, Theme.TEXT);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tp.leftMargin = dp(12);
                row.addView(t, tp);
                return row;
            }
        };
        startList.setAdapter(startAdapter);
        startList.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                launch(startShown.get(pos));
            }
        });
        startList.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                showAppMenu(startShown.get(pos), null);
                return true;
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(10);
        startPanel.addView(startList, lp);

        LinearLayout foot = new LinearLayout(this);
        TextView bSet = menuButton("Réglages");
        bSet.setGravity(Gravity.CENTER);
        bSet.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeStartMenu(); showSettings(); }
        });
        TextView bDesk = menuButton("Bureau");
        bDesk.setGravity(Gravity.CENTER);
        bDesk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { closeStartMenu(); showEditMenu(); }
        });
        LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        f1.rightMargin = dp(8);
        foot.addView(bSet, f1);
        foot.addView(bDesk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = dp(10);
        startPanel.addView(foot, fp);

        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(dp(420), dp(560), Gravity.BOTTOM | Gravity.START);
        startMenu.addView(startPanel, pp);
        root.addView(startMenu, root.indexOfChild(dragLayer), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void filterStart() {
        String q = IconIndex.strip(startSearch.getText().toString());
        startShown.clear();
        ArrayList<AppEntry> vis = visibleApps();
        for (int i = 0; i < vis.size(); i++) {
            AppEntry e = vis.get(i);
            if (q.length() == 0 || e.sortKey.contains(q) || e.pkg.toLowerCase(Locale.ROOT).contains(q)) startShown.add(e);
        }
        startAdapter.notifyDataSetChanged();
    }

    private void showStartMenu(boolean focusSearch) {
        if (!desk || startMenu == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int barH = taskbar != null && taskbar.getHeight() > 0 ? taskbar.getHeight() : dp(72);
        int maxH = dm.heightPixels - insetTop - insetBottom - barH - dp(60);
        FrameLayout.LayoutParams pp = (FrameLayout.LayoutParams) startPanel.getLayoutParams();
        pp.width = Math.min(dp(420), dm.widthPixels - dp(24));
        pp.height = Math.max(dp(280), Math.min(dp(600), maxH));
        pp.leftMargin = dp(10);
        pp.bottomMargin = insetBottom + barH + dp(24);
        startPanel.setLayoutParams(pp);
        startSearch.setText("");
        filterStart();
        startList.setSelection(0);
        startMenu.setVisibility(View.VISIBLE);
        startOpen = true;
        if (focusSearch) focusStartSearch();
    }

    private void focusStartSearch() {
        startSearch.requestFocus();
        ui.postDelayed(new Runnable() {
            public void run() {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(startSearch, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }

    private void closeStartMenu() {
        if (!startOpen || startMenu == null) return;
        startOpen = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(startSearch.getWindowToken(), 0);
        startSearch.clearFocus();
        startMenu.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------------ modèle de l'accueil

    private void initHomeDefaults() {
        items = new ArrayList<HomeItem>();
        if (desk) {
            int[] cs = builtinSpan(Builtins.CLOCK), ws = builtinSpan(Builtins.WEATHER);
            items.add(new HomeItem(HomeItem.BUILTIN, 0, 0, 0, cs[0], cs[1], Builtins.CLOCK));
            items.add(new HomeItem(HomeItem.BUILTIN, 0, Math.min(cs[0], Math.max(0, homeCols - ws[0])), 0, ws[0], ws[1], Builtins.WEATHER));
            prefs.setDeskSized(true);
            prefs.setHomePages(2);
            saveHome();
            return;
        }
        items.add(new HomeItem(HomeItem.BUILTIN, 0, 0, 0, 4, 2, Builtins.CLOCK));
        items.add(new HomeItem(HomeItem.BUILTIN, 0, 0, 2, 4, 2, Builtins.STATUS));
        items.add(new HomeItem(HomeItem.BUILTIN, 0, 0, 4, 4, 1, Builtins.SEARCH));
        prefs.setHomePages(2);
        saveHome();
    }

    private void saveHome() {
        prefs.setHomeItemsRaw(HomeItem.serializeAll(items));
        if (!cellLayouts.isEmpty()) prefs.setHomePages(cellLayouts.size());
    }

    private void updatePageUi() {
        homeDots.setCount(cellLayouts.size());
        if (desk) refreshDeskPages();
    }

    private CellLayout newPage() {
        CellLayout cl = new CellLayout(this, homeCols, homeRows);
        cl.setPadding(dp(8), dp(4), dp(8), dp(4));
        return cl;
    }

    private void rebuildHome() {
        updatables.clear();
        cellLayouts.clear();
        int n = Math.max(1, prefs.homePages());
        ArrayList<View> pages = new ArrayList<View>();
        for (int p = 0; p < n; p++) {
            CellLayout cl = newPage();
            cellLayouts.add(cl);
            pages.add(cl);
        }
        for (int i = items.size() - 1; i >= 0; i--) {
            HomeItem it = items.get(i);
            it.view = null;
            // la grille a pu changer (autre écran) : on garde tout dans les limites
            if (it.sx > homeCols) it.sx = homeCols;
            if (it.sy > homeRows) it.sy = homeRows;
            if (it.x + it.sx > homeCols) it.x = Math.max(0, homeCols - it.sx);
            if (it.y + it.sy > homeRows) it.y = Math.max(0, homeRows - it.sy);
            if (it.page >= n) it.page = n - 1;
            if (it.type == HomeItem.APP && !appsLoaded) continue;
            View v = createItemView(it);
            if (v == null) {
                items.remove(i);
                continue;
            }
            it.view = v;
        }
        for (int i = 0; i < items.size(); i++) {
            HomeItem it = items.get(i);
            if (it.view != null) {
                cellLayouts.get(it.page).addView(it.view, new CellLayout.LP(it.x, it.y, it.sx, it.sy));
            }
        }
        int keep = homePager.getPageCount() > 0 ? homePager.getCurrentPage() : 0;
        homePager.setPages(pages, keep);
        updatePageUi();
        saveHome();
        for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
    }

    private View createItemView(final HomeItem it) {
        if (it.type == HomeItem.APP) {
            AppEntry e = byId.get(it.data);
            if (e == null) return null;
            return makeAppView(e, homeIconPx, it);
        }
        if (it.type == HomeItem.BUILTIN) {
            View v = Builtins.create(this, it.data, this);
            if (v == null) return null;
            if (v instanceof Builtins.Updatable) updatables.add((Builtins.Updatable) v);
            WidgetFrame bf = new WidgetFrame(this);
            bf.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            bf.setLongPressListener(new WidgetFrame.LongPressListener() {
                public boolean onLongPress() { return beginDrag(it, it.view); }
            });
            return bf;
        }
        if (it.type == HomeItem.FOLDER) {
            Folder f = folderById(it.data);
            if (f == null) return null;
            return makeFolderView(f, homeIconPx, it);
        }
        if (it.type == HomeItem.SHORTCUT) {
            Shortcuts.Sc sc = shortcuts.get(it.data);
            if (sc == null) return null;
            return makeShortcutView(sc, homeIconPx, it);
        }
        // widget Android
        int id;
        try {
            id = Integer.parseInt(it.data);
        } catch (NumberFormatException ex) {
            return null;
        }
        try {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
            if (info == null) return null;
            final AppWidgetHostView hv = widgetHost.createView(this, id, info);
            WidgetFrame wf = new WidgetFrame(this);
            wf.addView(hv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            wf.setLongPressListener(new WidgetFrame.LongPressListener() {
                public boolean onLongPress() { return beginDrag(it, it.view); }
            });
            wf.setSizeListener(new WidgetFrame.SizeListener() {
                public void onSize(int w, int h) {
                    float d = getResources().getDisplayMetrics().density;
                    int wdp = Math.round(w / d), hdp = Math.round(h / d);
                    try { hv.updateAppWidgetSize(null, wdp, hdp, wdp, hdp); } catch (RuntimeException ignored) { }
                }
            });
            return wf;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Raccourci d'application (accueil ou tiroir). */
    private View makeAppView(final AppEntry e, int iconSize, final HomeItem item) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Theme.cell(this));
        cell.setPadding(dp(2), dp(4), dp(2), dp(2));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cell.addView(iv, new LinearLayout.LayoutParams(iconSize, iconSize));
        TextView tv = text(e.label, Theme.vt323, 18, item != null ? 0xFFFFFFFF : Theme.TEXT);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        if (item != null) tv.setShadowLayer(3f, 0, 1f, Theme.BG);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        tv.setVisibility(prefs.labels() ? View.VISIBLE : View.GONE);
        cell.addView(tv, lp);
        bindIcon(iv, e);
        cell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { launch(e); }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                if (item != null) beginDrag(item, v);
                else showAppMenu(e, null);
                return true;
            }
        });
        return cell;
    }

    // ------------------------------------------------------------------ raccourcis (web, apps, épinglés)

    private Bitmap shortcutIcon(Shortcuts.Sc sc) {
        Bitmap b = scIcons.get(sc.id);
        if (b == null) {
            b = icons.shortcutTile(shortcuts.loadIcon(sc.id), sc.label, Theme.ACCENTS[sc.color % Theme.ACCENTS.length]);
            scIcons.put(sc.id, b);
        }
        return b;
    }

    private View makeShortcutView(final Shortcuts.Sc sc, int iconSize, final HomeItem item) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Theme.cell(this));
        cell.setPadding(dp(2), dp(4), dp(2), dp(2));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(shortcutIcon(sc));
        cell.addView(iv, new LinearLayout.LayoutParams(iconSize, iconSize));
        TextView tv = text(sc.label, Theme.vt323, 18, 0xFFFFFFFF);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setShadowLayer(3f, 0, 1f, Theme.BG);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        tv.setVisibility(prefs.labels() ? View.VISIBLE : View.GONE);
        cell.addView(tv, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { launchShortcut(sc); }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                beginDrag(item, v);
                return true;
            }
        });
        return cell;
    }

    private void launchShortcut(Shortcuts.Sc sc) {
        try {
            if (sc.kind == Shortcuts.URL) {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(sc.payload));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } else if (sc.kind == Shortcuts.INTENT) {
                Intent i = Intent.parseUri(sc.payload, 0);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } else {
                String[] p = sc.payload.split("\n", 2);
                if (p.length < 2 || !ShortcutCompat.start(this, p[0], p[1])) {
                    toast("Raccourci indisponible (l'app l'a peut-être retiré)");
                }
            }
        } catch (Exception ex) {
            toast("Impossible d'ouvrir ce raccourci");
        }
    }

    /** Ajoute un raccourci à l'accueil ; renvoie faux s'il n'y a plus de place. */
    private boolean placeShortcut(Shortcuts.Sc sc) {
        if (placeNewItem(new HomeItem(HomeItem.SHORTCUT, 0, 0, 0, 1, 1, sc.id))) return true;
        shortcuts.remove(sc.id);
        toast("Accueil plein : impossible d'ajouter le raccourci");
        return false;
    }

    /** Place les raccourcis reçus d'autres applications (demandes d'épinglage). */
    private void processPendingShortcuts() {
        if (homePager == null || cellLayouts == null || cellLayouts.isEmpty()) return;
        ArrayList<String> ids = shortcuts.takePending();
        for (int i = 0; i < ids.size(); i++) {
            Shortcuts.Sc sc = shortcuts.get(ids.get(i));
            if (sc != null) placeShortcut(sc);
        }
    }

    private EditText shortcutField(String hint) {
        EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint(hint);
        q.setHintTextColor(Theme.DIM);
        q.setTextColor(Theme.CYAN);
        q.setTypeface(Theme.vt323);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        q.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        q.setPadding(dp(10), dp(6), dp(13), dp(9));
        return q;
    }

    /** Raccourci vers un site web (ouvert dans le navigateur par défaut). */
    private void showWebShortcutDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ RACCOURCI WEB", Theme.pixel, 11, Theme.GOLD));
        final EditText url = shortcutField("> adresse (ex. exemple.com)");
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(url, rowParams(14));
        final EditText name = shortcutField("> nom affiché");
        box.addView(name, rowParams(10));
        TextView ok = menuButton("Ajouter à l'accueil");
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String u = url.getText().toString().trim();
                if (u.length() == 0) { toast("Entre une adresse"); return; }
                if (!u.contains("://")) u = "https://" + u;
                Uri uri = Uri.parse(u);
                String host = uri.getHost();
                String scheme = uri.getScheme();
                if (host == null || host.length() == 0 || scheme == null
                        || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
                    toast("Adresse invalide");
                    return;
                }
                String label = name.getText().toString().trim();
                if (label.length() == 0) label = host.startsWith("www.") ? host.substring(4) : host;
                d.dismiss();
                placeShortcut(shortcuts.add(Shortcuts.URL, label, u));
            }
        });
        box.addView(ok, rowParams(14));
        d.show();
        sizeDialog(d, 0);
    }

    /** Liste des raccourcis que les applications installées savent créer (ACTION_CREATE_SHORTCUT). */
    private void showShortcutPicker() {
        final PackageManager pm = getPackageManager();
        final List<ResolveInfo> ris = new ArrayList<ResolveInfo>();
        try {
            List<ResolveInfo> all = pm.queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT), 0);
            for (int i = 0; i < all.size(); i++) {
                if (!all.get(i).activityInfo.packageName.equals(getPackageName())) ris.add(all.get(i));
            }
        } catch (RuntimeException ignored) { }
        if (ris.isEmpty()) {
            toast("Aucune application n'offre de raccourcis");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        box.addView(text("★ RACCOURCIS D'APPLICATIONS", Theme.pixel, 10, Theme.GOLD));
        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Theme.withAlpha(Theme.CYAN, 60)));
        lv.setDividerHeight(dp(1));
        lv.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return ris.size(); }
            public Object getItem(int i) { return ris.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View convert, ViewGroup parent) {
                ResolveInfo ri = ris.get(pos);
                String l = String.valueOf(ri.loadLabel(pm));
                String a = String.valueOf(ri.activityInfo.applicationInfo.loadLabel(pm));
                TextView t = text(l.equals(a) ? l : a + " : " + l, Theme.vt323, 24, Theme.TEXT);
                t.setPadding(dp(4), dp(10), dp(4), dp(10));
                return t;
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                ResolveInfo ri = ris.get(pos);
                Intent i = new Intent(Intent.ACTION_CREATE_SHORTCUT);
                i.setClassName(ri.activityInfo.packageName, ri.activityInfo.name);
                d.dismiss();
                try {
                    startActivityForResult(i, REQ_SHORTCUT);
                } catch (RuntimeException ex) {
                    toast("Impossible d'ouvrir cette application");
                }
            }
        });
        box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));
        d.show();
        sizeDialog(d, 0);
    }

    /** Résultat d'une application qui vient de créer un raccourci (ancienne méthode, toujours très répandue). */
    private void handleCreatedShortcut(Intent data) {
        Intent target = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT);
        if (target == null) {
            toast("Raccourci non créé");
            return;
        }
        String name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
        Bitmap icon = null;
        Object raw = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON);
        if (raw instanceof Bitmap) {
            icon = (Bitmap) raw;
        } else {
            Intent.ShortcutIconResource res = data.getParcelableExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE);
            if (res != null) {
                try {
                    android.content.res.Resources r = getPackageManager().getResourcesForApplication(res.packageName);
                    int id = r.getIdentifier(res.resourceName, null, null);
                    if (id != 0) icon = ShortcutCompat.toBitmap(r.getDrawable(id));
                } catch (Exception ignored) { }
            }
        }
        Shortcuts.Sc sc = shortcuts.add(Shortcuts.INTENT, name, target.toUri(0));
        shortcuts.saveIcon(sc.id, icon);
        placeShortcut(sc);
    }

    private void attachItem(HomeItem it) {
        if (it.view == null) it.view = createItemView(it);
        if (it.view == null) return;
        cellLayouts.get(it.page).addView(it.view, new CellLayout.LP(it.x, it.y, it.sx, it.sy));
    }

    /** Place un nouvel élément sur la première page qui a de la place (en commençant par la courante). */
    private boolean placeNewItem(HomeItem it) {
        int n = cellLayouts.size();
        int start = homePager.getCurrentPage();
        for (int k = 0; k < n; k++) {
            int p = (start + k) % n;
            int[] s = cellLayouts.get(p).firstFree(it.sx, it.sy);
            if (s != null) {
                it.page = p; it.x = s[0]; it.y = s[1];
                items.add(it);
                attachItem(it);
                if (it.view == null) { items.remove(it); return false; }
                saveHome();
                homePager.setCurrentPage(p, true);
                return true;
            }
        }
        if (n < MAX_PAGES) {
            CellLayout cl = newPage();
            cellLayouts.add(cl);
            homePager.addPage(cl);
            updatePageUi();
            it.page = n; it.x = 0; it.y = 0;
            items.add(it);
            attachItem(it);
            if (it.view == null) { items.remove(it); return false; }
            saveHome();
            homePager.setCurrentPage(n, true);
            return true;
        }
        return false;
    }

    private void addAppToHome(AppEntry e) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).type == HomeItem.APP && items.get(i).data.equals(e.id())) {
                toast(e.label + " est déjà sur l'accueil");
                return;
            }
        }
        if (placeNewItem(new HomeItem(HomeItem.APP, 0, 0, 0, 1, 1, e.id()))) {
            toast(e.label + " ajoutée à l'accueil");
            closeStartMenu();
            closeDrawer(true);
        } else {
            toast("Plus de place sur l'accueil");
        }
    }

    private void removeItem(HomeItem it) {
        items.remove(it);
        if (it.view != null && it.view.getParent() instanceof ViewGroup) {
            ((ViewGroup) it.view.getParent()).removeView(it.view);
        }
        if (it.type == HomeItem.WIDGET) {
            try { widgetHost.deleteAppWidgetId(Integer.parseInt(it.data)); } catch (RuntimeException ignored) { }
        }
        if (it.type == HomeItem.SHORTCUT) {
            shortcuts.remove(it.data);
            scIcons.remove(it.data);
        }
        it.view = null;
        saveHome();
    }

    private boolean pageIsEmpty(int p) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).page == p) return false;
        return true;
    }

    private void addPageManually() {
        if (cellLayouts.size() >= MAX_PAGES) { toast("Maximum " + MAX_PAGES + " pages"); return; }
        CellLayout cl = newPage();
        cellLayouts.add(cl);
        homePager.addPage(cl);
        updatePageUi();
        saveHome();
        homePager.setCurrentPage(cellLayouts.size() - 1, true);
    }

    private void deleteCurrentPage() {
        int p = homePager.getCurrentPage();
        if (cellLayouts.size() <= 1) { toast("Il faut au moins une page"); return; }
        if (!pageIsEmpty(p)) { toast("Videz d'abord la page"); return; }
        for (int i = 0; i < items.size(); i++) if (items.get(i).page > p) items.get(i).page--;
        prefs.setHomePages(cellLayouts.size() - 1);
        rebuildHome();
        homePager.setCurrentPage(Math.min(p, cellLayouts.size() - 1), false);
    }

    // ------------------------------------------------------------------ glisser-déposer

    private boolean inView(View v, float rx, float ry) {
        if (v.getVisibility() != View.VISIBLE) return false;
        int[] l = new int[2];
        v.getLocationOnScreen(l);
        return rx >= l[0] && rx <= l[0] + v.getWidth() && ry >= l[1] && ry <= l[1] + v.getHeight();
    }

    private boolean beginDrag(HomeItem it, View v) {
        if (dragging || v == null) return false;
        // le doigt a bougé depuis le début du geste (balayage de page) ou la page n'est pas stable :
        // ce n'est pas un appui long, on ne déplace rien
        if (gMoved || !homePager.isSettled()) return false;
        if (prefs.lockHome()) {
            toast("Accueil verrouillé");
            showItemMenu(it);
            return true;
        }
        ViewGroup parent = v.getParent() instanceof ViewGroup ? (ViewGroup) v.getParent() : null;
        if (parent == null) return false;
        dragging = true;
        dragMoved = false;
        dragItem = it;
        dragGhostSource = v;
        dragStartX = lastRawX;
        dragStartY = lastRawY;
        edgeDir = 0;
        dropValid = false;
        dropMerge = null;
        hoverZone = 0;

        int w = Math.max(v.getWidth(), 1), h = Math.max(v.getHeight(), 1);
        Drawable d;
        if (it.type == HomeItem.WIDGET) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Theme.withAlpha(Theme.PANEL, 210));
            g.setStroke(dp(2), Theme.CYAN);
            g.setCornerRadius(dp(4));
            d = g;
        } else {
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(bm));
            d = new BitmapDrawable(getResources(), bm);
        }
        ghost = new ImageView(this);
        ghost.setImageDrawable(d);
        ghost.setScaleType(ImageView.ScaleType.FIT_XY);
        ghost.setAlpha(0.92f);
        ghost.setScaleX(1.08f);
        ghost.setScaleY(1.08f);
        dragLayer.addView(ghost, new FrameLayout.LayoutParams(w, h));

        parent.removeView(v);
        zoneUninstall.setVisibility(it.type == HomeItem.APP ? View.VISIBLE : View.GONE);
        setZone(zoneRemove, Theme.RED, false);
        setZone(zoneUninstall, Theme.PINK, false);
        dragBar.setVisibility(View.VISIBLE);
        moveGhost(lastRawX, lastRawY);
        updateDropTarget(lastRawX, lastRawY);
        root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);

        // annule le geste en cours côté vues : la suite est gérée ici
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, lastRawX, lastRawY, 0);
        root.dispatchTouchEvent(cancel);
        cancel.recycle();
        return true;
    }

    private int liftPx() { return dp(28); }

    private void moveGhost(float rx, float ry) {
        if (ghost == null) return;
        int[] l = new int[2];
        dragLayer.getLocationOnScreen(l);
        ghost.setTranslationX(rx - l[0] - ghost.getLayoutParams().width / 2f);
        ghost.setTranslationY(ry - l[1] - ghost.getLayoutParams().height / 2f - liftPx());
    }

    private void handleDragTouch(MotionEvent ev) {
        float x = ev.getRawX(), y = ev.getRawY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                float dx = x - dragStartX, dy = y - dragStartY;
                if (!dragMoved && Math.sqrt(dx * dx + dy * dy) > ViewConfiguration.get(this).getScaledTouchSlop() * 1.5f) {
                    dragMoved = true;
                }
                moveGhost(x, y);
                updateDropTarget(x, y);
                break;
            case MotionEvent.ACTION_UP:
                endDrag(x, y, false);
                break;
            case MotionEvent.ACTION_CANCEL:
                endDrag(x, y, true);
                break;
            default:
                break;
        }
    }

    private void clearHighlights() {
        for (int i = 0; i < cellLayouts.size(); i++) cellLayouts.get(i).clearHighlight();
    }

    private void updateDropTarget(float rx, float ry) {
        if (!dragging || dragItem == null) return;
        // zones du haut
        int zone = 0;
        if (inView(zoneRemove, rx, ry)) zone = 1;
        else if (inView(zoneUninstall, rx, ry)) zone = 2;
        if (zone != hoverZone) {
            hoverZone = zone;
            setZone(zoneRemove, Theme.RED, zone == 1);
            setZone(zoneUninstall, Theme.PINK, zone == 2);
        }
        updateEdge(rx);
        clearHighlights();
        dropMerge = null;
        if (zone != 0) { dropValid = false; return; }

        int page = homePager.getCurrentPage();
        if (page < 0 || page >= cellLayouts.size()) return;
        CellLayout cl = cellLayouts.get(page);
        int[] l = new int[2];
        cl.getLocationOnScreen(l);
        float cx = rx - l[0];
        float cy = ry - liftPx() - l[1];
        float px = cx - dragItem.sx * cl.cellW() / 2f;
        float py = cy - dragItem.sy * cl.cellH() / 2f;
        if (dragItem.type == HomeItem.APP) {
            View under = cl.childAtPoint(cx, cy);
            HomeItem tgt = null;
            for (int i = 0; under != null && i < items.size(); i++) {
                HomeItem o = items.get(i);
                if (o != dragItem && o.view == under && o.page == page
                        && (o.type == HomeItem.APP || o.type == HomeItem.FOLDER)) tgt = o;
            }
            if (tgt != null) {
                float ix = under.getWidth() * 0.22f, iy = under.getHeight() * 0.22f;
                if (cx > under.getLeft() + ix && cx < under.getRight() - ix
                        && cy > under.getTop() + iy && cy < under.getBottom() - iy) {
                    dropMerge = tgt;
                    cl.showHighlight(tgt.x, tgt.y, 1, 1, true);
                    dropValid = true;
                    dropPage = page;
                    return;
                }
            }
        }
        int[] cell = cl.cellFor(px, py, dragItem.sx, dragItem.sy);
        int[] spot = cl.isFree(cell[0], cell[1], dragItem.sx, dragItem.sy, null)
                ? cell : cl.nearestFree(cell[0], cell[1], dragItem.sx, dragItem.sy);
        if (spot != null) {
            cl.showHighlight(spot[0], spot[1], dragItem.sx, dragItem.sy, true);
            dropValid = true;
            dropPage = page;
            dropX = spot[0];
            dropY = spot[1];
        } else {
            cl.showHighlight(cell[0], cell[1], dragItem.sx, dragItem.sy, false);
            dropValid = false;
        }
    }

    private final Runnable edgeRun = new Runnable() {
        public void run() {
            if (!dragging || edgeDir == 0) return;
            switchPageDuringDrag(edgeDir);
            ui.postDelayed(this, 800);
        }
    };

    private void updateEdge(float rx) {
        int w = getResources().getDisplayMetrics().widthPixels;
        int dir = rx < dp(30) ? -1 : (rx > w - dp(30) ? 1 : 0);
        if (dir != edgeDir) {
            edgeDir = dir;
            ui.removeCallbacks(edgeRun);
            if (dir != 0) ui.postDelayed(edgeRun, 550);
        }
    }

    private void switchPageDuringDrag(int dir) {
        int target = homePager.getCurrentPage() + dir;
        if (target < 0) return;
        if (target >= cellLayouts.size()) {
            if (dir > 0 && cellLayouts.size() < MAX_PAGES) {
                CellLayout cl = newPage();
                cellLayouts.add(cl);
                homePager.addPage(cl);
                updatePageUi();
            } else {
                return;
            }
        }
        homePager.setCurrentPage(target, true);
        ui.postDelayed(new Runnable() {
            public void run() { if (dragging) updateDropTarget(lastRawX, lastRawY); }
        }, 300);
    }

    private void restoreItem(HomeItem it, View v) {
        if (v == null) return;
        if (v.getParent() == null && it.page < cellLayouts.size()) {
            cellLayouts.get(it.page).addView(v, new CellLayout.LP(it.x, it.y, it.sx, it.sy));
        }
    }

    private void endDrag(float rx, float ry, boolean cancel) {
        if (!dragging) return;
        dragging = false;
        ui.removeCallbacks(edgeRun);
        edgeDir = 0;
        HomeItem it = dragItem;
        View v = dragGhostSource;
        int zone = cancel ? 0 : hoverZone;
        boolean valid = dropValid;
        HomeItem merge = dropMerge;
        dropMerge = null;
        boolean moved = dragMoved;
        int tp = dropPage, tx = dropX, ty = dropY;

        if (ghost != null) dragLayer.removeView(ghost);
        ghost = null;
        dragBar.setVisibility(View.GONE);
        clearHighlights();
        dragItem = null;
        dragGhostSource = null;
        hoverZone = 0;

        if (it == null) return;
        if (cancel) { restoreItem(it, v); return; }
        if (!moved) {
            restoreItem(it, v);
            showItemMenu(it);
            return;
        }
        if (zone == 1) {
            it.view = v;
            removeItem(it);
            return;
        }
        if (zone == 2 && it.type == HomeItem.APP) {
            restoreItem(it, v);
            AppEntry e = byId.get(it.data);
            if (e != null) uninstall(e);
            return;
        }
        if (valid && merge != null && it.type == HomeItem.APP) {
            it.view = v;
            mergeIntoTarget(it, merge);
            return;
        }
        if (valid && tp >= 0 && tp < cellLayouts.size()) {
            it.page = tp;
            it.x = tx;
            it.y = ty;
            cellLayouts.get(tp).addView(v, new CellLayout.LP(tx, ty, it.sx, it.sy));
            saveHome();
        } else {
            restoreItem(it, v);
        }
    }

    // ------------------------------------------------------------------ appui long sur le vide

    private void onEmptyLongPress(float rx, float ry) {
        if (homePager == null || cellLayouts.isEmpty()) return;
        if (!inView(homePager, rx, ry)) return;
        CellLayout cl = cellLayouts.get(homePager.getCurrentPage());
        int[] l = new int[2];
        cl.getLocationOnScreen(l);
        if (cl.childAtPoint(rx - l[0], ry - l[1]) != null) return;
        showEditMenu();
    }

    private void showEditMenu() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ ACCUEIL", Theme.pixel, 11, Theme.GOLD));

        if (!prefs.lockHome()) {
            TextView bw = menuButton("Ajouter un widget…");
            bw.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); showWidgetPicker(); }
            });
            box.addView(bw, rowParams(14));

            TextView bsw = menuButton("Raccourci web…");
            bsw.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); showWebShortcutDialog(); }
            });
            box.addView(bsw, rowParams(10));

            TextView bsa = menuButton("Raccourci d'application…");
            bsa.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); showShortcutPicker(); }
            });
            box.addView(bsa, rowParams(10));

            TextView bf = menuButton("Nouveau dossier…");
            bf.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); newFolderOnHome(); }
            });
            box.addView(bf, rowParams(10));

            TextView bp = menuButton("Ajouter une page");
            bp.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); addPageManually(); }
            });
            box.addView(bp, rowParams(10));

            TextView bd = menuButton("Supprimer cette page");
            bd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); deleteCurrentPage(); }
            });
            box.addView(bd, rowParams(10));
        }

        TextView bl = menuButton(prefs.lockHome() ? "Déverrouiller l'accueil" : "Verrouiller l'accueil");
        bl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                prefs.setLockHome(!prefs.lockHome());
                toast(prefs.lockHome() ? "Accueil verrouillé" : "Accueil déverrouillé");
            }
        });
        box.addView(bl, rowParams(prefs.lockHome() ? 14 : 10));

        TextView bs = menuButton("Réglages…");
        bs.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showSettings(); }
        });
        box.addView(bs, rowParams(10));

        d.show();
        sizeDialog(d, 0);
    }

    // ------------------------------------------------------------------ widgets Android

    private static final class PickerEntry {
        String title, sub, builtin;
        AppWidgetProviderInfo info;
    }

    /** Taille par défaut (en cellules) d'un widget interne. En mode bureau, elle est calculée en dp pour rester compacte. */
    private int[] builtinSpan(String name) {
        if (!desk) return Builtins.span(name);
        int[] dpSize = builtinDp(name, false);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float cw, ch;
        if (!cellLayouts.isEmpty() && cellLayouts.get(0).cellW() > 0) {
            cw = cellLayouts.get(0).cellW();
            ch = cellLayouts.get(0).cellH();
        } else {
            cw = (Math.max(dm.widthPixels, dm.heightPixels) - dp(16)) / (float) homeCols;
            ch = (Math.min(dm.widthPixels, dm.heightPixels) - dp(60)) / (float) homeRows;
        }
        int sx = (int) Math.ceil(dpSize[0] * dm.density / cw);
        int sy = (int) Math.ceil(dpSize[1] * dm.density / ch);
        return new int[]{Math.max(1, Math.min(homeCols, sx)), Math.max(1, Math.min(homeRows, sy))};
    }

    /** Taille souhaitée (min = false) ou minimale (min = true) d'un widget interne, en dp. */
    private static int[] builtinDp(String name, boolean min) {
        if (Builtins.CLOCK.equals(name)) return min ? new int[]{200, 110} : new int[]{300, 150};
        if (Builtins.WEATHER.equals(name)) return min ? new int[]{300, 150} : new int[]{340, 170};
        if (Builtins.STATUS.equals(name)) return min ? new int[]{220, 110} : new int[]{280, 130};
        return min ? new int[]{200, 44} : new int[]{340, 48}; // recherche
    }

    /** Mise à jour 0.5.0 : convertit les positions de l'ancienne grille du bureau vers la grille plus fine. */
    private void remapDeskItems(int oc, int orr) {
        float kc = homeCols / (float) oc, kr = homeRows / (float) orr;
        for (int i = 0; i < items.size(); i++) {
            HomeItem it = items.get(i);
            if (it.type == HomeItem.BUILTIN && !prefs.deskSized()) {
                int[] s = builtinSpan(it.data);
                it.sx = s[0];
                it.sy = s[1];
                it.x = Math.min(homeCols - it.sx, Math.round(it.x * kc));
                it.y = Math.min(homeRows - it.sy, Math.round(it.y * kr));
            } else if (it.sx == 1 && it.sy == 1) {
                // icône / dossier / raccourci : reste au centre de son ancienne case
                it.x = Math.min(homeCols - 1, (int) ((it.x + 0.5f) * kc));
                it.y = Math.min(homeRows - 1, (int) ((it.y + 0.5f) * kr));
            } else {
                it.sx = Math.max(1, Math.min(homeCols, Math.round(it.sx * kc)));
                it.sy = Math.max(1, Math.min(homeRows, Math.round(it.sy * kr)));
                it.x = Math.max(0, Math.min(homeCols - it.sx, Math.round(it.x * kc)));
                it.y = Math.max(0, Math.min(homeRows - it.sy, Math.round(it.y * kr)));
            }
        }
        prefs.setDeskSized(true);
        prefs.setHomeItemsRaw(HomeItem.serializeAll(items));
        remapFrom = null;
    }

    /** Mise à jour 0.4.0 : les widgets internes du mode bureau qui avaient la grande taille par défaut deviennent compacts. */
    private void shrinkDeskBuiltins() {
        for (int i = 0; i < items.size(); i++) {
            HomeItem it = items.get(i);
            if (it.type == HomeItem.BUILTIN && it.sx == 4 && it.sy == 2
                    && (Builtins.CLOCK.equals(it.data) || Builtins.WEATHER.equals(it.data) || Builtins.STATUS.equals(it.data))) {
                int[] s = builtinSpan(it.data);
                it.sx = s[0];
                it.sy = s[1];
            }
        }
        prefs.setDeskSized(true);
        prefs.setHomeItemsRaw(HomeItem.serializeAll(items));
    }

    private float cellWpx() {
        if (!cellLayouts.isEmpty() && cellLayouts.get(0).cellW() > 0) return cellLayouts.get(0).cellW();
        return (getResources().getDisplayMetrics().widthPixels - dp(16)) / (float) homeCols;
    }

    private float cellHpx() {
        if (!cellLayouts.isEmpty() && cellLayouts.get(0).cellH() > 0) return cellLayouts.get(0).cellH();
        return dp(86);
    }

    private int[] widgetSpan(AppWidgetProviderInfo info) {
        int sx = (int) Math.ceil(info.minWidth / cellWpx());
        int sy = (int) Math.ceil(info.minHeight / cellHpx());
        return new int[]{Math.max(1, Math.min(homeCols, sx)), Math.max(1, Math.min(homeRows, sy))};
    }

    private void showWidgetPicker() {
        final ArrayList<PickerEntry> list = new ArrayList<PickerEntry>();
        String[] names = {Builtins.CLOCK, Builtins.WEATHER, Builtins.STATUS, Builtins.SEARCH};
        for (int i = 0; i < names.length; i++) {
            PickerEntry pe = new PickerEntry();
            pe.title = Builtins.title(names[i]);
            int[] s = builtinSpan(names[i]);
            pe.sub = "Colibri Neon · " + s[0] + "×" + s[1];
            pe.builtin = names[i];
            list.add(pe);
        }
        PackageManager pm = getPackageManager();
        ArrayList<PickerEntry> ext = new ArrayList<PickerEntry>();
        List<AppWidgetProviderInfo> providers = widgetManager.getInstalledProviders();
        for (int i = 0; i < providers.size(); i++) {
            AppWidgetProviderInfo info = providers.get(i);
            PickerEntry pe = new PickerEntry();
            String label;
            try { label = info.loadLabel(pm); } catch (RuntimeException ex) { label = null; }
            pe.title = label == null ? info.provider.getShortClassName() : label;
            String app;
            try {
                app = pm.getApplicationLabel(pm.getApplicationInfo(info.provider.getPackageName(), 0)).toString();
            } catch (PackageManager.NameNotFoundException ex) {
                app = info.provider.getPackageName();
            }
            int[] s = widgetSpan(info);
            pe.sub = app + " · " + s[0] + "×" + s[1];
            pe.info = info;
            ext.add(pe);
        }
        final Collator col = Collator.getInstance(Locale.getDefault());
        col.setStrength(Collator.PRIMARY);
        Collections.sort(ext, new Comparator<PickerEntry>() {
            public int compare(PickerEntry a, PickerEntry b) {
                int c = col.compare(a.sub, b.sub);
                return c != 0 ? c : col.compare(a.title, b.title);
            }
        });
        list.addAll(ext);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        box.addView(text("★ WIDGETS", Theme.pixel, 11, Theme.GOLD));
        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Theme.withAlpha(Theme.CYAN, 60)));
        lv.setDividerHeight(dp(1));
        lv.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        lv.setVerticalScrollBarEnabled(false);
        lv.setAdapter(new BaseAdapter() {
            public int getCount() { return list.size(); }
            public Object getItem(int i) { return list.get(i); }
            public long getItemId(int i) { return i; }

            public View getView(int pos, View convert, ViewGroup parent) {
                final PickerEntry pe = list.get(pos);
                LinearLayout row = new LinearLayout(HomeActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(4), dp(10), dp(4), dp(10));
                final ImageView pv = new ImageView(HomeActivity.this);
                pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                pv.setBackground(Theme.panel(HomeActivity.this, Theme.PANEL_ALT, Theme.withAlpha(Theme.CYAN, 120),
                        Theme.withAlpha(Theme.PINK, 120), 2));
                pv.setPadding(dp(4), dp(4), dp(6), dp(6));
                row.addView(pv, new LinearLayout.LayoutParams(dp(92), dp(64)));
                LinearLayout col2 = new LinearLayout(HomeActivity.this);
                col2.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = text(pe.title, Theme.vt323, 24, Theme.TEXT);
                t1.setSingleLine(true);
                t1.setEllipsize(TextUtils.TruncateAt.END);
                TextView t2 = text(pe.sub, Theme.vt323, 18, Theme.DIM);
                t2.setSingleLine(true);
                t2.setEllipsize(TextUtils.TruncateAt.END);
                col2.addView(t1);
                col2.addView(t2);
                LinearLayout.LayoutParams cp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                cp2.leftMargin = dp(12);
                row.addView(col2, cp2);
                if (pe.builtin != null) {
                    pv.setImageBitmap(icons.asset("start-here"));
                } else {
                    final String tag = pe.info.provider.flattenToString();
                    pv.setTag(tag);
                    pool.execute(new Runnable() {
                        public void run() {
                            Drawable dr = null;
                            try { dr = pe.info.loadPreviewImage(HomeActivity.this, 0); } catch (RuntimeException ignored) { }
                            if (dr == null) {
                                try { dr = pe.info.loadIcon(HomeActivity.this, 0); } catch (RuntimeException ignored) { }
                            }
                            final Drawable fd = dr;
                            ui.post(new Runnable() {
                                public void run() {
                                    if (tag.equals(pv.getTag()) && fd != null) pv.setImageDrawable(fd);
                                }
                            });
                        }
                    });
                }
                return row;
            }
        });
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                PickerEntry pe = list.get(pos);
                d.dismiss();
                if (pe.builtin != null) addBuiltin(pe.builtin);
                else startAddWidget(pe.info);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(10);
        box.addView(lv, lp);
        d.show();
        sizeDialog(d, (int) (getResources().getDisplayMetrics().heightPixels * 0.72f));
    }

    private void addBuiltin(String name) {
        int[] s = builtinSpan(name);
        if (!placeNewItem(new HomeItem(HomeItem.BUILTIN, 0, 0, 0, s[0], s[1], name))) {
            toast("Plus de place sur l'accueil");
        }
    }

    private void startAddWidget(AppWidgetProviderInfo info) {
        int id;
        try {
            id = widgetHost.allocateAppWidgetId();
        } catch (RuntimeException ex) {
            toast("Widgets indisponibles");
            return;
        }
        pendingWidgetId = id;
        pendingInfo = info;
        boolean ok = false;
        try { ok = widgetManager.bindAppWidgetIdIfAllowed(id, info.provider); } catch (RuntimeException ignored) { }
        if (ok) {
            configureOrPlace();
        } else {
            Intent i = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            i.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
            try {
                startActivityForResult(i, REQ_BIND);
            } catch (RuntimeException ex) {
                cancelPendingWidget();
                toast("Impossible d'ajouter ce widget");
            }
        }
    }

    private void configureOrPlace() {
        if (pendingInfo != null && pendingInfo.configure != null) {
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, pendingWidgetId, 0, REQ_CONFIG, null);
                return;
            } catch (ActivityNotFoundException ex) {
                // on tente quand même de placer le widget sans configuration
            } catch (SecurityException ex) {
                cancelPendingWidget();
                toast("Configuration du widget refusée");
                return;
            }
        }
        placePendingWidget();
    }

    private void placePendingWidget() {
        if (pendingInfo == null || pendingWidgetId < 0) return;
        int[] s = widgetSpan(pendingInfo);
        HomeItem it = new HomeItem(HomeItem.WIDGET, 0, 0, 0, s[0], s[1], String.valueOf(pendingWidgetId));
        if (!placeNewItem(it)) {
            cancelPendingWidget();
            toast("Plus de place sur l'accueil");
            return;
        }
        pendingWidgetId = -1;
        pendingInfo = null;
    }

    private void cancelPendingWidget() {
        if (pendingWidgetId >= 0) {
            try { widgetHost.deleteAppWidgetId(pendingWidgetId); } catch (RuntimeException ignored) { }
        }
        pendingWidgetId = -1;
        pendingInfo = null;
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_BIND) {
            if (result == RESULT_OK) configureOrPlace();
            else cancelPendingWidget();
        } else if (req == REQ_CONFIG) {
            if (result == RESULT_OK) placePendingWidget();
            else cancelPendingWidget();
        } else if (req == REQ_SHORTCUT) {
            if (result == RESULT_OK && data != null) handleCreatedShortcut(data);
        } else if (req == REQ_WALL) {
            if (result == RESULT_OK && data != null && data.getData() != null) importWallpaper(data.getData());
        }
    }

    // ------------------------------------------------------------------ fond d'écran personnalisé

    private java.io.File wallFile() { return new java.io.File(getFilesDir(), "wallpaper.jpg"); }

    private void applyWallpaper() {
        if (bg == null) return;
        Bitmap b = null;
        if (prefs.wallCustom() && wallFile().exists()) {
            try { b = BitmapFactory.decodeFile(wallFile().getAbsolutePath()); } catch (RuntimeException | OutOfMemoryError ignored) { }
        }
        bg.setPhoto(b);
    }

    private String wallLabel() {
        return prefs.wallCustom() ? "PERSO" : (prefs.wallAnim() ? "ANIMÉ" : "FIXE");
    }

    private void pickWallpaper() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "Choisir une image"), REQ_WALL);
        } catch (RuntimeException ex) {
            toast("Aucune app pour choisir une image");
        }
    }

    private void importWallpaper(final Uri uri) {
        toast("Chargement de l'image…");
        final DisplayMetrics dm = getResources().getDisplayMetrics();
        new Thread(new Runnable() {
            public void run() {
                boolean ok = false;
                try {
                    int max = Math.max(dm.widthPixels, dm.heightPixels);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    java.io.InputStream in = getContentResolver().openInputStream(uri);
                    BitmapFactory.decodeStream(in, null, o);
                    in.close();
                    int sample = 1;
                    while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = sample;
                    in = getContentResolver().openInputStream(uri);
                    Bitmap b = BitmapFactory.decodeStream(in, null, o);
                    in.close();
                    if (b != null) {
                        java.io.FileOutputStream out = new java.io.FileOutputStream(wallFile());
                        b.compress(Bitmap.CompressFormat.JPEG, 92, out);
                        out.close();
                        b.recycle();
                        ok = true;
                    }
                } catch (Exception | OutOfMemoryError ex) {
                    ok = false;
                }
                final boolean fok = ok;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (fok) {
                            prefs.setWallCustom(true);
                            applyWallpaper();
                            toast("Fond d'écran appliqué");
                        } else {
                            toast("Image illisible");
                        }
                    }
                });
            }
        }).start();
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ex) {
            toast("Impossible d'ouvrir le lien");
        }
    }

    private void showResizeDialog(final HomeItem it) {
        final boolean horiz, vert;
        final int minX, minY;
        if (it.type == HomeItem.BUILTIN) {
            // widgets internes : toujours redimensionnables, avec une taille minimale qui garde le contenu lisible
            int[] md = builtinDp(it.data, true);
            float dens = getResources().getDisplayMetrics().density;
            horiz = true;
            vert = true;
            minX = Math.max(1, Math.min(it.sx, (int) Math.ceil(md[0] * dens / cellWpx())));
            minY = Math.max(1, Math.min(it.sy, (int) Math.ceil(md[1] * dens / cellHpx())));
        } else {
            AppWidgetProviderInfo info = null;
            try { info = widgetManager.getAppWidgetInfo(Integer.parseInt(it.data)); } catch (RuntimeException ignored) { }
            if (info == null || info.resizeMode == 0) {
                toast("Ce widget n'est pas redimensionnable");
                return;
            }
            horiz = (info.resizeMode & AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0;
            vert = (info.resizeMode & AppWidgetProviderInfo.RESIZE_VERTICAL) != 0;
            minX = horiz ? Math.max(1, Math.min(homeCols, (int) Math.ceil(info.minResizeWidth / cellWpx()))) : it.sx;
            minY = vert ? Math.max(1, Math.min(homeRows, (int) Math.ceil(info.minResizeHeight / cellHpx()))) : it.sy;
        }
        final int[] cur = {it.sx, it.sy};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ TAILLE", Theme.pixel, 11, Theme.GOLD));
        final TextView sizeView = text(cur[0] + " × " + cur[1], Theme.vt323, 34, Theme.CYAN);
        sizeView.setGravity(Gravity.CENTER);
        box.addView(sizeView, rowParams(14));

        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        final TextView wMinus = menuButton("−"), wPlus = menuButton("+");
        wMinus.setGravity(Gravity.CENTER);
        wPlus.setGravity(Gravity.CENTER);
        r1.addView(text("Largeur", Theme.vt323, 24, Theme.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r1.addView(wMinus, new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = dp(10);
        r1.addView(wPlus, gap);
        box.addView(r1, rowParams(12));

        LinearLayout r2 = new LinearLayout(this);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        final TextView hMinus = menuButton("−"), hPlus = menuButton("+");
        hMinus.setGravity(Gravity.CENTER);
        hPlus.setGravity(Gravity.CENTER);
        r2.addView(text("Hauteur", Theme.vt323, 24, Theme.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r2.addView(hMinus, new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT);
        gap2.leftMargin = dp(10);
        r2.addView(hPlus, gap2);
        box.addView(r2, rowParams(10));

        View.OnClickListener step = new View.OnClickListener() {
            public void onClick(View v) {
                int nx = cur[0], ny = cur[1];
                if (v == wMinus && horiz) nx = Math.max(minX, nx - 1);
                if (v == wPlus && horiz) nx = Math.min(homeCols, nx + 1);
                if (v == hMinus && vert) ny = Math.max(minY, ny - 1);
                if (v == hPlus && vert) ny = Math.min(homeRows, ny + 1);
                CellLayout cl = cellLayouts.get(it.page);
                if (cl.isFree(it.x, it.y, nx, ny, it.view)) {
                    cur[0] = nx;
                    cur[1] = ny;
                    it.sx = nx;
                    it.sy = ny;
                    CellLayout.LP lp = (CellLayout.LP) it.view.getLayoutParams();
                    lp.sx = nx;
                    lp.sy = ny;
                    it.view.requestLayout();
                    cl.requestLayout();
                    saveHome();
                    sizeView.setText(nx + " × " + ny);
                } else {
                    toast("Pas assez de place ici");
                }
            }
        };
        wMinus.setOnClickListener(step);
        wPlus.setOnClickListener(step);
        hMinus.setOnClickListener(step);
        hPlus.setOnClickListener(step);

        TextView ok = menuButton("OK");
        ok.setGravity(Gravity.CENTER);
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        box.addView(ok, rowParams(16));
        d.show();
        sizeDialog(d, 0);
    }

    // ------------------------------------------------------------------ chargement des applications

    private void loadApps() {
        pool.execute(new Runnable() {
            public void run() {
                PackageManager pm = getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
                final ArrayList<AppEntry> list = new ArrayList<AppEntry>();
                for (int i = 0; i < ris.size(); i++) {
                    ActivityInfo ai = ris.get(i).activityInfo;
                    if (ai == null || ai.packageName.equals(getPackageName())) continue;
                    String label;
                    try {
                        CharSequence cs = ris.get(i).loadLabel(pm);
                        label = cs == null ? ai.packageName : cs.toString();
                    } catch (RuntimeException ex) {
                        label = ai.packageName;
                    }
                    list.add(new AppEntry(label, ai.packageName, ai.name));
                }
                final Collator col = Collator.getInstance(Locale.getDefault());
                col.setStrength(Collator.PRIMARY);
                Collections.sort(list, new Comparator<AppEntry>() {
                    public int compare(AppEntry a, AppEntry b) {
                        return col.compare(a.label, b.label);
                    }
                });
                ui.post(new Runnable() {
                    public void run() {
                        allApps = list;
                        byId.clear();
                        for (int i = 0; i < list.size(); i++) byId.put(list.get(i).id(), list.get(i));
                        appsLoaded = true;
                        pruneFolders();
                        ensureDock();
                        refreshDock();
                        filter(false);
                        if (!dragging) rebuildHome();
                    }
                });
                int style = prefs.style();
                for (int i = 0; i < list.size(); i++) icons.get(list.get(i), style);
            }
        });
    }

    private ArrayList<AppEntry> visibleApps() {
        LinkedHashSet<String> hidden = prefs.hidden();
        boolean showHidden = prefs.showHidden();
        ArrayList<AppEntry> out = new ArrayList<AppEntry>();
        for (int i = 0; i < allApps.size(); i++) {
            AppEntry e = allApps.get(i);
            if (showHidden || !hidden.contains(e.id())) out.add(e);
        }
        return out;
    }

    private void filter(boolean resetPage) {
        String q = IconIndex.strip(search.getText().toString());
        shown.clear();
        ArrayList<AppEntry> vis = visibleApps();
        for (int i = 0; i < vis.size(); i++) {
            AppEntry e = vis.get(i);
            if (q.length() == 0 || e.sortKey.contains(q) || e.pkg.toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(e);
            }
        }
        drawerCount.setText(shown.size() + (shown.size() > 1 ? " applications" : " application"));
        rebuildDrawerKeeping(resetPage);
        for (int i = 0; i < updatables.size(); i++) updatables.get(i).update();
    }

    private void runSearchAction() {
        if (shown.size() > 0) {
            launch(shown.get(0));
        } else {
            String q = search.getText().toString().trim();
            if (q.length() > 0) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(q))));
                } catch (RuntimeException ex) {
                    toast("Aucun navigateur disponible");
                }
            }
        }
    }

    // ------------------------------------------------------------------ tiroir paginé

    private void rebuildDrawer() { rebuildDrawerKeeping(false); }

    private void rebuildDrawerKeeping(boolean resetPage) {
        if (appPager == null) return;
        int h = appPager.getHeight();
        if (h <= 0) { drawerDirty = true; return; }
        int cols = prefs.columns();
        int w = getResources().getDisplayMetrics().widthPixels - dp(28);
        drawerIconPx = Math.min(dp(76), Math.round(w / (float) cols * 0.66f));
        int labelH = prefs.labels() ? dp(24) : 0;
        int rowH = drawerIconPx + labelH + dp(14);
        int rows = Math.max(3, h / rowH);
        int per = cols * rows;
        ArrayList<Object> cellsL = new ArrayList<Object>();
        if (search.getText().toString().trim().length() == 0) {
            cellsL.addAll(folders);
            for (int i = 0; i < shown.size(); i++) if (folderOf(shown.get(i).id()) == null) cellsL.add(shown.get(i));
        } else {
            cellsL.addAll(shown);
        }
        int pages = Math.max(1, (cellsL.size() + per - 1) / per);
        ArrayList<View> views = new ArrayList<View>();
        for (int p = 0; p < pages; p++) {
            CellLayout cl = new CellLayout(this, cols, rows);
            for (int i = 0; i < per; i++) {
                int idx = p * per + i;
                if (idx >= cellsL.size()) break;
                Object o = cellsL.get(idx);
                View cv = o instanceof Folder ? makeFolderView((Folder) o, drawerIconPx, null)
                        : makeAppView((AppEntry) o, drawerIconPx, null);
                cl.addView(cv, new CellLayout.LP(i % cols, i / cols, 1, 1));
            }
            views.add(cl);
        }
        int keep = resetPage ? 0 : Math.min(appPager.getCurrentPage(), pages - 1);
        appPager.setPages(views, keep);
        drawerDots.setCount(pages);
    }

    private void openDrawer(final boolean focusSearch) {
        if (drawerOpen) {
            if (focusSearch) focusSearchField();
            return;
        }
        drawerOpen = true;
        drawer.animate().cancel();
        drawer.setVisibility(View.VISIBLE);
        drawer.setTranslationY(root.getHeight());
        drawer.animate().translationY(0).setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(new Runnable() {
                    public void run() { if (focusSearch) focusSearchField(); }
                }).start();
    }

    private void focusSearchField() {
        search.requestFocus();
        ui.postDelayed(new Runnable() {
            public void run() {
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }

    private void closeDrawer(boolean animate) {
        if (!drawerOpen) return;
        drawerOpen = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
        if (search.getText().length() > 0) search.setText("");
        appPager.setCurrentPage(0, false);
        drawer.animate().cancel();
        if (animate) {
            drawer.animate().translationY(root.getHeight()).setDuration(180)
                    .withEndAction(new Runnable() {
                        public void run() { if (!drawerOpen) drawer.setVisibility(View.INVISIBLE); }
                    }).start();
        } else {
            drawer.setTranslationY(root.getHeight());
            drawer.setVisibility(View.INVISIBLE);
        }
    }

    // ------------------------------------------------------------------ dock

    private ArrayList<String> defaultDock() {
        PackageManager pm = getPackageManager();
        ArrayList<String> out = new ArrayList<String>();
        Intent[] probes = {
                new Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
                new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")),
                new Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        };
        for (int p = 0; p < probes.length; p++) {
            List<ResolveInfo> r = pm.queryIntentActivities(probes[p], PackageManager.MATCH_DEFAULT_ONLY);
            AppEntry found = null;
            for (int i = 0; i < r.size() && found == null; i++) {
                if (r.get(i).activityInfo == null) continue;
                String pkg = r.get(i).activityInfo.packageName;
                for (int j = 0; j < allApps.size(); j++) {
                    if (allApps.get(j).pkg.equals(pkg)) { found = allApps.get(j); break; }
                }
            }
            if (found != null && !out.contains(found.id()) && out.size() < DOCK_MAX) out.add(found.id());
        }
        return out;
    }

    private void ensureDock() {
        if (!prefs.dockInitialised() && allApps.size() > 0) prefs.setDock(defaultDock());
    }

    private void refreshDock() {
        dockRow.removeAllViews();
        ArrayList<String> ids = prefs.dock();
        for (int i = 0; i < ids.size() && i < dockMax(); i++) {
            final AppEntry e = byId.get(ids.get(i));
            if (e == null) continue;
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(Theme.cell(this));
            iv.setPadding(dp(2), dp(2), dp(2), dp(2));
            iv.setClickable(true);
            iv.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { launch(e); }
            });
            iv.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) { showAppMenu(e, null); return true; }
            });
            bindIcon(iv, e);
            iv.setPadding(dp(3), dp(3), dp(3), dp(3));
            LinearLayout.LayoutParams lp = desk ? new LinearLayout.LayoutParams(dp(48), dp(48))
                    : new LinearLayout.LayoutParams(0, dp(72), 1f);
            lp.leftMargin = dp(desk ? 4 : 5);
            lp.rightMargin = dp(desk ? 4 : 5);
            dockRow.addView(iv, lp);
        }
    }

    private int dockMax() { return desk ? 10 : DOCK_MAX; }

    private void pin(AppEntry e) {
        ArrayList<String> ids = prefs.dock();
        if (ids.contains(e.id())) return;
        if (ids.size() >= dockMax()) { toast((desk ? "Barre des tâches pleine (" : "Dock plein (") + dockMax() + " max)"); return; }
        ids.add(e.id());
        prefs.setDock(ids);
        refreshDock();
    }

    private void moveInDock(AppEntry e, int dir) {
        ArrayList<String> ids = prefs.dock();
        int i = ids.indexOf(e.id());
        int j = i + dir;
        if (i < 0 || j < 0 || j >= ids.size()) return;
        String t = ids.get(i);
        ids.set(i, ids.get(j));
        ids.set(j, t);
        prefs.setDock(ids);
        refreshDock();
    }

    private void applyIconChange(AppEntry e, String value) {
        prefs.setIconOverride(e.id(), value);
        icons.clear();
        rebuildDrawerKeeping(false);
        rebuildHome();
        refreshDock();
    }

    private void showIconPicker(final AppEntry e) {
        final ArrayList<String> all = icons.allIconNames();
        // les icônes maison (rh-*) d'abord
        Collections.sort(all, new Comparator<String>() {
            public int compare(String a, String b) {
                boolean ra = a.startsWith("rh-"), rb = b.startsWith("rh-");
                if (ra != rb) return ra ? -1 : 1;
                return a.compareTo(b);
            }
        });
        final ArrayList<String> list = new ArrayList<String>(all);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        box.addView(text("★ ICÔNE · " + e.label, Theme.pixel, 10, Theme.GOLD));

        final EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setHint("> filtrer…");
        q.setHintTextColor(Theme.DIM);
        q.setTextColor(Theme.CYAN);
        q.setTypeface(Theme.vt323);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        q.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        q.setPadding(dp(10), dp(6), dp(13), dp(9));
        LinearLayout.LayoutParams qp = rowParams(10);
        box.addView(q, qp);

        final android.widget.GridView gv = new android.widget.GridView(this);
        gv.setNumColumns(4);
        gv.setVerticalSpacing(dp(6));
        gv.setHorizontalSpacing(dp(6));
        gv.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        gv.setVerticalScrollBarEnabled(false);
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return list.size(); }
            public Object getItem(int i) { return list.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View convert, ViewGroup parent) {
                ImageView iv = convert instanceof ImageView ? (ImageView) convert : new ImageView(HomeActivity.this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(62)));
                iv.setImageBitmap(icons.asset(list.get(pos)));
                return iv;
            }
        };
        gv.setAdapter(ad);
        gv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                d.dismiss();
                applyIconChange(e, list.get(pos));
            }
        });
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                String f = ed.toString().trim().toLowerCase(Locale.ROOT);
                list.clear();
                for (int i = 0; i < all.size(); i++) if (all.get(i).contains(f)) list.add(all.get(i));
                ad.notifyDataSetChanged();
            }
        });
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        gp.topMargin = dp(10);
        box.addView(gv, gp);

        LinearLayout row = new LinearLayout(this);
        TextView bOrig = menuButton("Originale");
        bOrig.setGravity(Gravity.CENTER);
        bOrig.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); applyIconChange(e, "@orig"); }
        });
        TextView bReset = menuButton("Par défaut");
        bReset.setGravity(Gravity.CENTER);
        bReset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); applyIconChange(e, null); }
        });
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r1.rightMargin = dp(8);
        row.addView(bOrig, r1);
        row.addView(bReset, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row, rowParams(10));
        d.show();
        sizeDialog(d, (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
    }

    private void unpin(AppEntry e) {
        ArrayList<String> ids = prefs.dock();
        ids.remove(e.id());
        prefs.setDock(ids);
        refreshDock();
    }

    // ------------------------------------------------------------------ icônes et lancement

    private void bindIcon(final ImageView iv, final AppEntry e) {
        final int style = prefs.style();
        final String tag = e.id() + "#" + style;
        iv.setTag(tag);
        Bitmap b = icons.getCached(e, style);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null);
        try {
            pool.execute(new Runnable() {
                public void run() {
                    final Bitmap bm = icons.get(e, style);
                    ui.post(new Runnable() {
                        public void run() {
                            if (tag.equals(iv.getTag())) iv.setImageBitmap(bm);
                        }
                    });
                }
            });
        } catch (RuntimeException ignored) {
            // pool arrêté pendant la fermeture
        }
    }

    private void launch(AppEntry e) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(e.component());
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(i);
            if (folderDialog != null) folderDialog.dismiss();
            closeStartMenu();
            closeDrawer(false);
        } catch (RuntimeException ex) {
            toast("Impossible de lancer " + e.label);
        }
    }

    private void uninstall(AppEntry e) {
        try {
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null)));
        } catch (RuntimeException ex) {
            toast("Désinstallation impossible");
        }
    }

    // ------------------------------------------------------------------ boîtes de dialogue

    private Dialog newDialog(LinearLayout content) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        content.setBackground(Theme.panel(this, Theme.PANEL, Theme.CYAN, Theme.PINK, 5));
        content.setPadding(dp(16), dp(16), dp(21), dp(21));
        d.setContentView(content);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(0x00000000));
        return d;
    }

    private void sizeDialog(Dialog d, int heightPx) {
        int w = Math.min(dp(340), getResources().getDisplayMetrics().widthPixels - dp(32));
        d.getWindow().setLayout(w, heightPx > 0 ? heightPx : ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private HomeItem homeItemForApp(AppEntry e) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).type == HomeItem.APP && items.get(i).data.equals(e.id())) return items.get(i);
        }
        return null;
    }

    // ------------------------------------------------------------------ dossiers

    private Folder folderById(String id) {
        for (int i = 0; i < folders.size(); i++) if (folders.get(i).id.equals(id)) return folders.get(i);
        return null;
    }

    private Folder folderOf(String appId) {
        for (int i = 0; i < folders.size(); i++) if (folders.get(i).apps.contains(appId)) return folders.get(i);
        return null;
    }

    private void saveFolders() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < folders.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(folders.get(i).serialize());
        }
        prefs.setFoldersRaw(sb.toString());
    }

    private void pruneFolders() {
        if (allApps.isEmpty()) return;
        boolean changed = false;
        for (int i = 0; i < folders.size(); i++) {
            ArrayList<String> a = folders.get(i).apps;
            for (int j = a.size() - 1; j >= 0; j--) {
                if (!byId.containsKey(a.get(j))) { a.remove(j); changed = true; }
            }
        }
        if (changed) saveFolders();
    }

    private void afterFolderChange() {
        saveFolders();
        if (folderDialog != null) { folderDialog.dismiss(); folderDialog = null; }
        rebuildDrawerKeeping(false);
        rebuildHome();
    }

    private Folder createFolder(String name) {
        String n = Folder.clean(name);
        if (n.length() == 0) n = "Dossier";
        folderSeq++;
        Folder f = new Folder("f" + System.currentTimeMillis() + "_" + folderSeq, n);
        folders.add(f);
        return f;
    }

    private void moveAppToFolder(Folder f, String appId) {
        for (int i = 0; i < folders.size(); i++) folders.get(i).apps.remove(appId);
        if (!f.apps.contains(appId)) f.apps.add(appId);
    }

    private void deleteFolder(Folder f) {
        folders.remove(f);
        afterFolderChange();
    }

    private HomeItem homeItemForFolder(Folder f) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).type == HomeItem.FOLDER && items.get(i).data.equals(f.id)) return items.get(i);
        }
        return null;
    }

    private interface NameCallback { void onName(String name); }

    private void promptName(String title, String initial, final NameCallback cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text(title, Theme.pixel, 10, Theme.GOLD));
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setText(initial);
        in.setSelectAllOnFocus(true);
        in.setTextColor(Theme.CYAN);
        in.setTypeface(Theme.vt323);
        in.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        in.setPadding(dp(10), dp(6), dp(13), dp(9));
        box.addView(in, rowParams(14));
        final Runnable ok = new Runnable() {
            public void run() {
                d.dismiss();
                cb.onName(in.getText().toString());
            }
        };
        in.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent ev) {
                ok.run();
                return true;
            }
        });
        TextView bOk = menuButton("OK");
        bOk.setGravity(Gravity.CENTER);
        bOk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ok.run(); }
        });
        box.addView(bOk, rowParams(14));
        d.show();
        sizeDialog(d, 0);
        d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
    }

    private void newFolderOnHome() {
        promptName("★ NOUVEAU DOSSIER", "Dossier", new NameCallback() {
            public void onName(String name) {
                Folder f = createFolder(name);
                saveFolders();
                if (!placeNewItem(new HomeItem(HomeItem.FOLDER, 0, 0, 0, 1, 1, f.id))) {
                    toast("Plus de place sur l'accueil (dossier créé dans le tiroir)");
                }
                rebuildDrawerKeeping(false);
                showAppChooser(f);
            }
        });
    }

    /** Dépose une app sur une autre app (nouveau dossier) ou sur un dossier (ajout). */
    private void mergeIntoTarget(HomeItem dragged, HomeItem target) {
        AppEntry de = byId.get(dragged.data);
        if (de == null) { restoreItem(dragged, dragged.view); return; }
        if (target.type == HomeItem.FOLDER) {
            Folder f = folderById(target.data);
            if (f == null) { restoreItem(dragged, dragged.view); return; }
            moveAppToFolder(f, de.id());
            items.remove(dragged);
            dragged.view = null;
            afterFolderChange();
            toast(de.label + " → " + f.name);
            return;
        }
        AppEntry te = byId.get(target.data);
        if (te == null) { restoreItem(dragged, dragged.view); return; }
        final Folder f = createFolder("Dossier");
        moveAppToFolder(f, te.id());
        moveAppToFolder(f, de.id());
        items.remove(dragged);
        dragged.view = null;
        target.type = HomeItem.FOLDER;
        target.data = f.id;
        afterFolderChange();
        promptName("★ NOM DU DOSSIER", f.name, new NameCallback() {
            public void onName(String name) {
                String n = Folder.clean(name);
                if (n.length() > 0) f.name = n;
                afterFolderChange();
            }
        });
    }

    private void showFolderChoice(final AppEntry e) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ DOSSIER · " + e.label, Theme.pixel, 10, Theme.GOLD));
        for (int i = 0; i < folders.size(); i++) {
            final Folder f = folders.get(i);
            TextView b = menuButton(f.name + "  (" + f.apps.size() + ")");
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    moveAppToFolder(f, e.id());
                    afterFolderChange();
                    toast(e.label + " → " + f.name);
                }
            });
            box.addView(b, rowParams(i == 0 ? 14 : 10));
        }
        TextView nb = menuButton("Nouveau dossier…");
        nb.setTextColor(Theme.LIME);
        nb.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                promptName("★ NOUVEAU DOSSIER", "Dossier", new NameCallback() {
                    public void onName(String name) {
                        Folder f = createFolder(name);
                        moveAppToFolder(f, e.id());
                        afterFolderChange();
                    }
                });
            }
        });
        box.addView(nb, rowParams(folders.isEmpty() ? 14 : 10));
        d.show();
        sizeDialog(d, 0);
    }

    private void showFolderMenu(final Folder f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        TextView t = text(f.name, Theme.vt323, 28, Theme.GOLD);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(t);
        TextView bOpen = menuButton("Ouvrir");
        bOpen.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showFolder(f); }
        });
        box.addView(bOpen, rowParams(14));
        TextView bRen = menuButton("Renommer…");
        bRen.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); renameFolder(f); }
        });
        box.addView(bRen, rowParams(10));
        TextView bCol = menuButton("Couleur…");
        bCol.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showFolderColor(f); }
        });
        box.addView(bCol, rowParams(10));
        final HomeItem onHome = homeItemForFolder(f);
        if (onHome != null) {
            TextView bRem = menuButton("Retirer de l'accueil");
            bRem.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    if (prefs.lockHome()) toast("Accueil verrouillé"); else removeItem(onHome);
                }
            });
            box.addView(bRem, rowParams(10));
        } else {
            TextView bAdd = menuButton("Ajouter à l'accueil");
            bAdd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    if (placeNewItem(new HomeItem(HomeItem.FOLDER, 0, 0, 0, 1, 1, f.id))) {
                        toast("Dossier ajouté à l'accueil");
                        closeDrawer(true);
                    } else {
                        toast("Plus de place sur l'accueil");
                    }
                }
            });
            box.addView(bAdd, rowParams(10));
        }
        TextView bDel = menuButton("Supprimer le dossier");
        bDel.setTextColor(Theme.RED);
        bDel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); deleteFolder(f); }
        });
        box.addView(bDel, rowParams(10));
        d.show();
        sizeDialog(d, 0);
    }

    /** Sélecteur de couleur : carré saturation/luminosité + barre de teinte. */
    private interface ColorListener { void onColor(int color); }

    private final class ColorPickerView extends View {
        private final float[] hsv = new float[]{45f, 1f, 1f};
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private ColorListener listener;
        private int mode; // 1 = carré, 2 = teinte

        ColorPickerView() { super(HomeActivity.this); }

        void setListener(ColorListener l) { listener = l; }

        ColorListener getListener() { return listener; }

        void setColor(int c) {
            android.graphics.Color.colorToHSV(c, hsv);
            invalidate();
        }

        int color() { return android.graphics.Color.HSVToColor(hsv); }

        private float barH() { return dp(30); }
        private float svH() { return getHeight() - barH() - dp(12); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), svh = svH();
            int hue = android.graphics.Color.HSVToColor(new float[]{hsv[0], 1f, 1f});
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, 0, w, 0, 0xFFFFFFFF, hue, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, svh, p);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, svh, 0x00000000, 0xFF000000, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, svh, p);
            int[] hs = new int[7];
            for (int i = 0; i < 7; i++) hs[i] = android.graphics.Color.HSVToColor(new float[]{i * 60f, 1f, 1f});
            float by = svh + dp(12);
            p.setShader(new android.graphics.LinearGradient(0, 0, w, 0, hs, null, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, by, w, by + barH(), p);
            p.setShader(null);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(0xFFFFFFFF);
            float mx = hsv[1] * w, my = (1f - hsv[2]) * svh;
            c.drawCircle(mx, my, dp(8), p);
            p.setColor(0xFF000000);
            c.drawCircle(mx, my, dp(10), p);
            float hx = hsv[0] / 360f * w;
            p.setColor(0xFFFFFFFF);
            c.drawRect(hx - dp(2), by - dp(2), hx + dp(2), by + barH() + dp(2), p);
            p.setStyle(android.graphics.Paint.Style.FILL);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float w = Math.max(1, getWidth()), svh = svH();
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                mode = e.getY() <= svh + dp(6) ? 1 : 2;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            }
            float x = Math.max(0, Math.min(w, e.getX()));
            if (mode == 1) {
                hsv[1] = x / w;
                hsv[2] = 1f - Math.max(0, Math.min(svh, e.getY())) / svh;
            } else {
                hsv[0] = Math.min(359.9f, x / w * 360f);
            }
            invalidate();
            if (listener != null) listener.onColor(color());
            return true;
        }
    }

    private void showFolderColor(final Folder f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ COULEUR · " + f.name, Theme.pixel, 10, Theme.GOLD));

        final ColorPickerView picker = new ColorPickerView();
        picker.setColor(f.color);
        box.addView(picker, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(230)));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final View swatch = new View(this);
        swatch.setBackground(Theme.panel(this, f.color, Theme.TEXT, Theme.dark(f.color, 0.45f), 3));
        row.addView(swatch, new LinearLayout.LayoutParams(dp(54), dp(46)));
        final EditText hex = new EditText(this);
        hex.setSingleLine(true);
        hex.setText(String.format("#%06X", f.color & 0xFFFFFF));
        hex.setTextColor(Theme.CYAN);
        hex.setTypeface(Theme.vt323);
        hex.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        hex.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(7)});
        hex.setBackground(Theme.panel(this, Theme.PANEL_ALT, Theme.CYAN, Theme.PINK, 3));
        hex.setPadding(dp(10), dp(4), dp(13), dp(7));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, dp(46), 1f);
        hp.leftMargin = dp(14);
        hp.rightMargin = dp(3);
        row.addView(hex, hp);
        box.addView(row, rowParams(12));

        final int[] cur = {f.color};
        final boolean[] busy = {false};
        picker.setListener(new ColorListener() {
            public void onColor(int c) {
                cur[0] = 0xFF000000 | (c & 0xFFFFFF);
                swatch.setBackground(Theme.panel(HomeActivity.this, cur[0], Theme.TEXT, Theme.dark(cur[0], 0.45f), 3));
                busy[0] = true;
                hex.setText(String.format("#%06X", cur[0] & 0xFFFFFF));
                busy[0] = false;
            }
        });
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable ed) {
                if (busy[0]) return;
                String t = ed.toString().trim().replace("#", "");
                if (t.length() != 6) return;
                try {
                    int c = 0xFF000000 | Integer.parseInt(t, 16);
                    cur[0] = c;
                    picker.setColor(c);
                    swatch.setBackground(Theme.panel(HomeActivity.this, c, Theme.TEXT, Theme.dark(c, 0.45f), 3));
                } catch (NumberFormatException ignored) { }
            }
        });

        // couleurs du thème
        int[] presets = {0xFF00F5FF, 0xFFFF00CC, 0xFFFFD700, 0xFF00FF88, 0xFFFF5577, 0xFF3B82F6, 0xFFFF8A1F, 0xFFA855F7};
        LinearLayout pr = new LinearLayout(this);
        for (int i = 0; i < presets.length; i++) {
            final int pc = presets[i];
            View sw = new View(this);
            sw.setBackground(Theme.panel(this, pc, Theme.TEXT, Theme.dark(pc, 0.45f), 2));
            sw.setClickable(true);
            sw.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    picker.setColor(pc);
                    picker.getListener().onColor(pc);
                }
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            sp.rightMargin = dp(6);
            pr.addView(sw, sp);
        }
        box.addView(pr, rowParams(12));

        LinearLayout btns = new LinearLayout(this);
        TextView bDef = menuButton("Par défaut");
        bDef.setGravity(Gravity.CENTER);
        bDef.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                f.color = Theme.GOLD;
                afterFolderChange();
            }
        });
        TextView bOk = menuButton("OK");
        bOk.setGravity(Gravity.CENTER);
        bOk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                f.color = cur[0];
                afterFolderChange();
            }
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b1.rightMargin = dp(8);
        btns.addView(bDef, b1);
        btns.addView(bOk, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btns, rowParams(14));
        d.show();
        sizeDialog(d, 0);
    }

    private void renameFolder(final Folder f) {
        promptName("★ RENOMMER", f.name, new NameCallback() {
            public void onName(String name) {
                String n = Folder.clean(name);
                if (n.length() > 0) f.name = n;
                afterFolderChange();
            }
        });
    }

    private void showFolder(final Folder f) {
        if (folderDialog != null) folderDialog.dismiss();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        folderDialog = d;
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            public void onDismiss(android.content.DialogInterface di) {
                if (folderDialog == d) folderDialog = null;
            }
        });
        TextView title = text(f.name, Theme.vt323, 32, f.color);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setClickable(true);
        title.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { renameFolder(f); }
        });
        box.addView(title);

        final ArrayList<AppEntry> members = new ArrayList<AppEntry>();
        for (int i = 0; i < f.apps.size(); i++) {
            AppEntry e = byId.get(f.apps.get(i));
            if (e != null) members.add(e);
        }
        if (members.isEmpty()) {
            box.addView(text("Dossier vide", Theme.vt323, 22, Theme.DIM), rowParams(16));
        } else {
            // glisser-déposer pour réorganiser : appui long sur une icône, puis glisser
            final int[] drag = {-1};
            final boolean[] moved = {false};
            final android.widget.GridView gv = new android.widget.GridView(this) {
                @Override
                public boolean dispatchTouchEvent(MotionEvent ev) {
                    if (drag[0] < 0) return super.dispatchTouchEvent(ev);
                    int act = ev.getActionMasked();
                    if (act == MotionEvent.ACTION_MOVE) {
                        int pos = pointToPosition((int) ev.getX(), (int) ev.getY());
                        if (pos >= 0 && pos != drag[0] && pos < members.size()) {
                            AppEntry m = members.remove(drag[0]);
                            members.add(pos, m);
                            drag[0] = pos;
                            moved[0] = true;
                            ((BaseAdapter) getAdapter()).notifyDataSetChanged();
                        }
                        return true;
                    }
                    if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        int idx = drag[0];
                        drag[0] = -1;
                        requestDisallowInterceptTouchEvent(false);
                        ((BaseAdapter) getAdapter()).notifyDataSetChanged();
                        if (moved[0]) {
                            ArrayList<String> ids = new ArrayList<String>();
                            for (int i = 0; i < members.size(); i++) ids.add(members.get(i).id());
                            for (int i = 0; i < f.apps.size(); i++) {
                                if (!ids.contains(f.apps.get(i))) ids.add(f.apps.get(i));
                            }
                            f.apps.clear();
                            f.apps.addAll(ids);
                            saveFolders();
                            rebuildDrawerKeeping(false);
                            rebuildHome();
                        } else if (act == MotionEvent.ACTION_UP && idx >= 0 && idx < members.size()) {
                            showAppMenu(members.get(idx), null);
                        }
                        return true;
                    }
                    return true;
                }
            };
            gv.setNumColumns(3);
            gv.setVerticalSpacing(dp(4));
            gv.setSelector(new ColorDrawable(0));
            gv.setVerticalScrollBarEnabled(false);
            gv.setAdapter(new BaseAdapter() {
                public int getCount() { return members.size(); }
                public Object getItem(int i) { return members.get(i); }
                public long getItemId(int i) { return i; }
                public View getView(final int pos, View convert, ViewGroup parent) {
                    View v = makeAppView(members.get(pos), dp(54), null);
                    v.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(92)));
                    v.setAlpha(drag[0] == pos ? 0.35f : 1f);
                    v.setOnLongClickListener(new View.OnLongClickListener() {
                        public boolean onLongClick(View view) {
                            drag[0] = pos;
                            moved[0] = false;
                            gv.requestDisallowInterceptTouchEvent(true);
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                            ((BaseAdapter) gv.getAdapter()).notifyDataSetChanged();
                            return true;
                        }
                    });
                    return v;
                }
            });
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            gp.topMargin = dp(12);
            box.addView(gv, gp);
        }
        LinearLayout row = new LinearLayout(this);
        TextView bAdd = menuButton("+ Apps");
        bAdd.setGravity(Gravity.CENTER);
        bAdd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showAppChooser(f); }
        });
        TextView bMore = menuButton("Options");
        bMore.setGravity(Gravity.CENTER);
        bMore.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showFolderMenu(f); }
        });
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r1.rightMargin = dp(8);
        row.addView(bAdd, r1);
        row.addView(bMore, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row, rowParams(12));
        d.show();
        int h = members.isEmpty() ? 0 : Math.min(
                (int) (getResources().getDisplayMetrics().heightPixels * 0.7f),
                dp(140) + ((members.size() + 2) / 3) * dp(96));
        sizeDialog(d, h);
    }

    /** Choix multiple : les apps cochées entrent dans le dossier. */
    private void showAppChooser(final Folder f) {
        final ArrayList<AppEntry> list = visibleApps();
        final boolean[] sel = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) sel[i] = f.apps.contains(list.get(i).id());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newDialog(box);
        box.addView(text("★ APPS · " + f.name, Theme.pixel, 10, Theme.GOLD));
        ListView lv = new ListView(this);
        lv.setDivider(new ColorDrawable(Theme.withAlpha(Theme.CYAN, 60)));
        lv.setDividerHeight(dp(1));
        lv.setVerticalScrollBarEnabled(false);
        lv.setSelector(new ColorDrawable(Theme.withAlpha(Theme.SELECT, 160)));
        final BaseAdapter ad = new BaseAdapter() {
            public int getCount() { return list.size(); }
            public Object getItem(int i) { return list.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int pos, View convert, ViewGroup parent) {
                AppEntry e = list.get(pos);
                LinearLayout row = new LinearLayout(HomeActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(4), dp(6), dp(4), dp(6));
                ImageView iv = new ImageView(HomeActivity.this);
                bindIcon(iv, e);
                row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
                TextView t = text(e.label, Theme.vt323, 24, Theme.TEXT);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tp.leftMargin = dp(12);
                row.addView(t, tp);
                row.addView(text(sel[pos] ? "[X]" : "[ ]", Theme.vt323, 26, sel[pos] ? Theme.LIME : Theme.DIM));
                return row;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                sel[pos] = !sel[pos];
                ad.notifyDataSetChanged();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(10);
        box.addView(lv, lp);
        TextView ok = menuButton("OK");
        ok.setGravity(Gravity.CENTER);
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                for (int i = 0; i < list.size(); i++) {
                    String id = list.get(i).id();
                    if (sel[i]) moveAppToFolder(f, id);
                    else f.apps.remove(id);
                }
                afterFolderChange();
            }
        });
        box.addView(ok, rowParams(12));
        d.show();
        sizeDialog(d, (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
    }

    private View makeFolderView(final Folder f, int iconSize, final HomeItem item) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackground(Theme.cell(this));
        cell.setPadding(dp(2), dp(4), dp(2), dp(2));
        cell.addView(new FolderIconView(f), new LinearLayout.LayoutParams(iconSize, iconSize));
        TextView tv = text(f.name, Theme.vt323, 18, item != null ? 0xFFFFFFFF : Theme.TEXT);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        if (item != null) tv.setShadowLayer(3f, 0, 1f, Theme.BG);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        tv.setVisibility(prefs.labels() ? View.VISIBLE : View.GONE);
        cell.addView(tv, lp);
        cell.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showFolder(f); }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                if (item != null) beginDrag(item, v);
                else showFolderMenu(f);
                return true;
            }
        });
        return cell;
    }

    /** Icône de dossier : cadre doré avec jusqu'à 4 aperçus d'applications. */
    private final class FolderIconView extends View {
        private final Folder f;
        private final android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        private boolean loading;

        FolderIconView(Folder f) {
            super(HomeActivity.this);
            this.f = f;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), sh = dp(3);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setColor(Theme.dark(f.color, 0.45f));
            c.drawRect(sh, sh, w, h, paint);
            paint.setColor(Theme.PANEL_ALT);
            c.drawRect(0, 0, w - sh, h - sh, paint);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(f.color);
            c.drawRect(dp(1), dp(1), w - sh - dp(1), h - sh - dp(1), paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            float pad = dp(6), gap = dp(3);
            float cw = (w - sh - 2 * pad - gap) / 2f;
            int style = prefs.style();
            boolean missing = false;
            for (int i = 0; i < 4 && i < f.apps.size(); i++) {
                AppEntry e = byId.get(f.apps.get(i));
                if (e == null) continue;
                Bitmap b = icons.getCached(e, style);
                if (b == null) { missing = true; continue; }
                float l = pad + (i % 2) * (cw + gap), t = pad + (i / 2) * (cw + gap);
                c.drawBitmap(b, null, new android.graphics.RectF(l, t, l + cw, t + cw), paint);
            }
            if (missing && !loading) {
                loading = true;
                final ArrayList<AppEntry> need = new ArrayList<AppEntry>();
                for (int i = 0; i < 4 && i < f.apps.size(); i++) {
                    AppEntry e = byId.get(f.apps.get(i));
                    if (e != null) need.add(e);
                }
                final int st = style;
                try {
                    pool.execute(new Runnable() {
                        public void run() {
                            for (int i = 0; i < need.size(); i++) icons.get(need.get(i), st);
                            loading = false;
                            postInvalidate();
                        }
                    });
                } catch (RuntimeException ex) {
                    loading = false;
                }
            }
        }
    }

    private Dialog newScrollDialog(LinearLayout box) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout outer = new LinearLayout(this);
        outer.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return newDialog(outer);
    }

    private void showAppMenu(final AppEntry e, final HomeItem fromHome) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView iv = new ImageView(this);
        bindIcon(iv, e);
        head.addView(iv, new LinearLayout.LayoutParams(dp(52), dp(52)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView nm = text(e.label, Theme.vt323, 28, Theme.GOLD);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        TextView pk = text(e.pkg, Theme.vt323, 17, Theme.DIM);
        pk.setSingleLine(true);
        pk.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        names.addView(nm);
        names.addView(pk);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        np.leftMargin = dp(12);
        head.addView(names, np);
        box.addView(head);

        // raccourcis proposés par l'application (comme l'appui long dans les autres launchers)
        final ArrayList<ShortcutCompat.Info> scs = ShortcutCompat.list(this, e.pkg);
        for (int k = 0; k < scs.size() && k < 6; k++) {
            final ShortcutCompat.Info si = scs.get(k);
            TextView bs = menuButton("› " + si.label);
            bs.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    if (!ShortcutCompat.start(HomeActivity.this, si.pkg, si.id)) toast("Raccourci indisponible");
                }
            });
            bs.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    d.dismiss();
                    if (prefs.lockHome()) { toast("Accueil verrouillé"); return true; }
                    Shortcuts.Sc sc = shortcuts.add(Shortcuts.PIN, si.label, si.pkg + "\n" + si.id);
                    shortcuts.saveIcon(sc.id, ShortcutCompat.icon(HomeActivity.this, si));
                    placeShortcut(sc);
                    return true;
                }
            });
            box.addView(bs, rowParams(k == 0 ? 12 : 6));
        }
        if (!scs.isEmpty()) {
            box.addView(text("Appui long sur un raccourci : l'ajouter à l'accueil", Theme.vt323, 16, Theme.DIM), rowParams(4));
        }

        final HomeItem onHome = fromHome != null ? fromHome : homeItemForApp(e);
        if (onHome != null) {
            TextView bRem = menuButton("Retirer de l'accueil");
            bRem.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); removeItem(onHome); }
            });
            box.addView(bRem, rowParams(14));
        } else {
            TextView bAdd = menuButton("Ajouter à l'accueil");
            bAdd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); addAppToHome(e); }
            });
            box.addView(bAdd, rowParams(14));
        }

        final boolean pinned = prefs.dock().contains(e.id());
        TextView bPin = menuButton(pinned ? "Retirer du dock" : "Épingler au dock");
        bPin.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                if (pinned) unpin(e); else pin(e);
            }
        });
        box.addView(bPin, rowParams(10));

        if (pinned) {
            final ArrayList<String> dockIds = prefs.dock();
            final int di = dockIds.indexOf(e.id());
            if (di > 0) {
                TextView bl = menuButton("◀ Dock : vers la gauche");
                bl.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { d.dismiss(); moveInDock(e, -1); }
                });
                box.addView(bl, rowParams(10));
            }
            if (di >= 0 && di < dockIds.size() - 1) {
                TextView br = menuButton("▶ Dock : vers la droite");
                br.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { d.dismiss(); moveInDock(e, 1); }
                });
                box.addView(br, rowParams(10));
            }
        }

        final Folder inFolder = folderOf(e.id());
        if (inFolder != null) {
            TextView bOut = menuButton("Sortir du dossier");
            bOut.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    d.dismiss();
                    inFolder.apps.remove(e.id());
                    afterFolderChange();
                }
            });
            box.addView(bOut, rowParams(10));
        }
        TextView bFold = menuButton(inFolder != null ? "Changer de dossier…" : "Mettre dans un dossier…");
        bFold.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showFolderChoice(e); }
        });
        box.addView(bFold, rowParams(10));

        TextView bIcon = menuButton("Changer l'icône…");
        bIcon.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); showIconPicker(e); }
        });
        box.addView(bIcon, rowParams(10));

        final LinkedHashSet<String> hidden = prefs.hidden();
        final boolean isHidden = hidden.contains(e.id());
        TextView bHide = menuButton(isHidden ? "Réafficher dans le tiroir" : "Masquer du tiroir");
        bHide.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                if (isHidden) hidden.remove(e.id()); else hidden.add(e.id());
                prefs.setHidden(hidden);
                filter(false);
            }
        });
        box.addView(bHide, rowParams(10));

        TextView bInfo = menuButton("Infos de l'application");
        bInfo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", e.pkg, null)));
                } catch (RuntimeException ex) {
                    toast("Infos indisponibles");
                }
            }
        });
        box.addView(bInfo, rowParams(10));

        TextView bDel = menuButton("Désinstaller");
        bDel.setTextColor(Theme.RED);
        bDel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); uninstall(e); }
        });
        box.addView(bDel, rowParams(10));

        d.show();
        sizeDialog(d, 0);
    }

    /** Menu affiché quand on relâche un élément d'accueil sans l'avoir déplacé. */
    private void showItemMenu(final HomeItem it) {
        if (it.type == HomeItem.APP) {
            AppEntry e = byId.get(it.data);
            if (e != null) showAppMenu(e, it);
            return;
        }
        if (it.type == HomeItem.FOLDER) {
            Folder f = folderById(it.data);
            if (f != null) showFolderMenu(f);
            return;
        }
        if (it.type == HomeItem.SHORTCUT) {
            final Shortcuts.Sc sc = shortcuts.get(it.data);
            if (sc == null) { removeItem(it); return; }
            LinearLayout sbox = new LinearLayout(this);
            sbox.setOrientation(LinearLayout.VERTICAL);
            final Dialog sd = newScrollDialog(sbox);
            TextView st = text(sc.label, Theme.vt323, 28, Theme.GOLD);
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            sbox.addView(st);
            TextView sp = text(sc.kind == Shortcuts.URL ? sc.payload : "Raccourci d'application", Theme.vt323, 17, Theme.DIM);
            sp.setSingleLine(true);
            sp.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            sbox.addView(sp);
            TextView so = menuButton("Ouvrir");
            so.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { sd.dismiss(); launchShortcut(sc); }
            });
            sbox.addView(so, rowParams(14));
            TextView sr = menuButton("Retirer de l'accueil");
            sr.setTextColor(Theme.RED);
            sr.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    sd.dismiss();
                    if (prefs.lockHome()) toast("Accueil verrouillé");
                    else removeItem(it);
                }
            });
            sbox.addView(sr, rowParams(10));
            sd.show();
            sizeDialog(sd, 0);
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        String title = it.type == HomeItem.BUILTIN ? Builtins.title(it.data) : "Widget";
        TextView t = text(title, Theme.vt323, 28, Theme.GOLD);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(t);

        if ((it.type == HomeItem.WIDGET || it.type == HomeItem.BUILTIN) && !prefs.lockHome()) {
            TextView bs = menuButton("Redimensionner…");
            bs.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); showResizeDialog(it); }
            });
            box.addView(bs, rowParams(14));
        }
        TextView br = menuButton("Retirer de l'accueil");
        br.setTextColor(Theme.RED);
        br.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                if (prefs.lockHome()) toast("Accueil verrouillé");
                else removeItem(it);
            }
        });
        box.addView(br, rowParams((it.type == HomeItem.WIDGET || it.type == HomeItem.BUILTIN) && !prefs.lockHome() ? 10 : 14));
        d.show();
        sizeDialog(d, 0);
    }

    private TextView toggle(String on, String off, boolean state) {
        TextView t = menuButton(state ? on : off);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(6), dp(15), dp(9));
        t.setTextColor(Theme.CYAN);
        return t;
    }

    private LinearLayout settingRow(String label, View control) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = text(label, Theme.vt323, 24, Theme.TEXT);
        row.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.rightMargin = dp(3);
        row.addView(control, cp);
        return row;
    }

    private void showSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final Dialog d = newScrollDialog(box);
        box.addView(text("★ RÉGLAGES", Theme.pixel, 11, Theme.GOLD));

        LinearLayout stepper = new LinearLayout(this);
        stepper.setGravity(Gravity.CENTER_VERTICAL);
        final TextView colsView = text(String.valueOf(prefs.columns()), Theme.vt323, 28, Theme.CYAN);
        colsView.setGravity(Gravity.CENTER);
        TextView minus = toggle("−", "−", true);
        TextView plus = toggle("+", "+", true);
        minus.setMinWidth(dp(40));
        plus.setMinWidth(dp(40));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setColumns(prefs.columns() - 1);
                colsView.setText(String.valueOf(prefs.columns()));
                drawerDirty = true;
                rebuildDrawerKeeping(true);
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setColumns(prefs.columns() + 1);
                colsView.setText(String.valueOf(prefs.columns()));
                drawerDirty = true;
                rebuildDrawerKeeping(true);
            }
        });
        stepper.addView(minus);
        stepper.addView(colsView, new LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT));
        stepper.addView(plus);
        box.addView(settingRow("Colonnes du tiroir", stepper), rowParams(16));

        final TextView tLabels = toggle("OUI", "NON", prefs.labels());
        tLabels.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setLabels(!prefs.labels());
                ((TextView) v).setText(prefs.labels() ? "OUI" : "NON");
                rebuildDrawerKeeping(false);
                rebuildHome();
            }
        });
        box.addView(settingRow("Noms des apps", tLabels), rowParams(12));

        final TextView tStyle = toggle("NÉON", "ORIGINAL", prefs.style() == Prefs.STYLE_NEON);
        tStyle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setStyle(prefs.style() == Prefs.STYLE_NEON ? Prefs.STYLE_ORIGINAL : Prefs.STYLE_NEON);
                ((TextView) v).setText(prefs.style() == Prefs.STYLE_NEON ? "NÉON" : "ORIGINAL");
                icons.clear();
                rebuildDrawerKeeping(false);
                rebuildHome();
                refreshDock();
            }
        });
        box.addView(settingRow("Style d'icônes", tStyle), rowParams(12));

        final TextView tHidden = toggle("OUI", "NON", prefs.showHidden());
        tHidden.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setShowHidden(!prefs.showHidden());
                ((TextView) v).setText(prefs.showHidden() ? "OUI" : "NON");
                filter(false);
            }
        });
        box.addView(settingRow("Voir les masquées", tHidden), rowParams(12));

        final TextView tLock = toggle("OUI", "NON", prefs.lockHome());
        tLock.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setLockHome(!prefs.lockHome());
                ((TextView) v).setText(prefs.lockHome() ? "OUI" : "NON");
            }
        });
        box.addView(settingRow("Verrouiller l'accueil", tLock), rowParams(12));

        final TextView tDesk = toggle("OUI", "NON", prefs.deskMode() == 1);
        tDesk.setText(prefs.deskMode() == 1 ? "OUI" : (prefs.deskMode() == 2 ? "AUTO" : "NON"));
        tDesk.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setDeskMode((prefs.deskMode() + 1) % 3);
                d.dismiss();
                toast(prefs.deskMode() == 0 ? "Mode bureau désactivé"
                        : (prefs.deskMode() == 1 ? "Mode bureau activé" : "Mode bureau : automatique (tablettes)"));
                recreate();
            }
        });
        box.addView(settingRow("Mode bureau", tDesk), rowParams(12));

        final TextView tWall = toggle("ANIMÉ", "FIXE", true);
        tWall.setText(wallLabel());
        tWall.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // ANIMÉ -> FIXE -> PERSO -> ANIMÉ
                if (prefs.wallCustom()) {
                    prefs.setWallCustom(false);
                    prefs.setWallAnim(true);
                } else if (prefs.wallAnim()) {
                    prefs.setWallAnim(false);
                } else if (wallFile().exists()) {
                    prefs.setWallCustom(true);
                } else {
                    pickWallpaper();
                    return;
                }
                bg.setAnimated(prefs.wallAnim());
                applyWallpaper();
                ((TextView) v).setText(wallLabel());
            }
        });
        box.addView(settingRow("Fond d'écran", tWall), rowParams(12));

        TextView bWall = menuButton("Choisir une image…");
        bWall.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); pickWallpaper(); }
        });
        box.addView(bWall, rowParams(10));

        TextView bDiscord = menuButton("Serveur Discord");
        bDiscord.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openLink(Config.DISCORD_URL); }
        });
        box.addView(bDiscord, rowParams(18));

        TextView bGit = menuButton("Code source (GitHub)");
        bGit.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openLink(Config.SOURCE_URL); }
        });
        box.addView(bGit, rowParams(10));

        final TextView tUpd = toggle("OUI", "NON", prefs.updCheck());
        tUpd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.setUpdCheck(!prefs.updCheck());
                ((TextView) v).setText(prefs.updCheck() ? "OUI" : "NON");
            }
        });
        box.addView(settingRow("Alerte nouvelle version", tUpd), rowParams(12));

        TextView bUpd = menuButton("Vérifier les mises à jour");
        bUpd.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkUpdates(true); }
        });
        box.addView(bUpd, rowParams(10));

        TextView bHome = menuButton("Launcher par défaut…");
        bHome.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                try {
                    startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
                } catch (RuntimeException ex) {
                    toast("Réglage indisponible");
                }
            }
        });
        box.addView(bHome, rowParams(18));

        TextView bClose = menuButton("Fermer");
        bClose.setGravity(Gravity.CENTER);
        bClose.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { d.dismiss(); }
        });
        box.addView(bClose, rowParams(10));

        box.addView(text("Colibri Neon · polices VT323, Orbitron et Press Start 2P (OFL)",
                Theme.vt323, 16, Theme.DIM), rowParams(14));

        d.show();
        sizeDialog(d, 0);
    }
}
