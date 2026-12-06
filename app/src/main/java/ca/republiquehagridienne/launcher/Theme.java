package ca.republiquehagridienne.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;

/** Palette et polices du thème République Hagridienne (reprises du thème KDE Plasma). */
final class Theme {
    static final int BG = 0xFF020818;        // fond nuit
    static final int PANEL = 0xFF0A1628;     // fenêtres
    static final int PANEL_ALT = 0xFF0D1F3C;
    static final int TEXT = 0xFFCCE0FF;
    static final int DIM = 0xFF8AA0C8;
    static final int CYAN = 0xFF00F5FF;
    static final int PINK = 0xFFFF00CC;
    static final int SELECT = 0xFFD400A8;    // rose de sélection
    static final int GOLD = 0xFFFFD700;
    static final int LIME = 0xFF00FF88;
    static final int RED = 0xFFFF5577;
    static final int BLUE = 0xFF3B82F6;
    static final int ORANGE = 0xFFFF8A1F;
    static final int PURPLE = 0xFFA855F7;

    static final int[] ACCENTS = {CYAN, PINK, GOLD, LIME, BLUE, ORANGE, PURPLE, RED};

    static Typeface vt323;       // texte courant
    static Typeface orbitron;    // titres
    static Typeface pixel;       // Press Start 2P

    static void init(Context c) {
        if (vt323 != null) return;
        try {
            vt323 = Typeface.createFromAsset(c.getAssets(), "fonts/VT323-Regular.ttf");
            orbitron = Typeface.createFromAsset(c.getAssets(), "fonts/Orbitron-VF.ttf");
            pixel = Typeface.createFromAsset(c.getAssets(), "fonts/PressStart2P-Regular.ttf");
        } catch (RuntimeException e) {
            vt323 = Typeface.MONOSPACE;
            orbitron = Typeface.DEFAULT_BOLD;
            pixel = Typeface.MONOSPACE;
        }
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    /** Fenêtre néon : fond plein, trait de 2 dp et ombre dure décalée, comme les boutons du site. */
    static Drawable panel(Context c, int fill, int stroke, int shadow, float shadowDp) {
        int off = dp(c, shadowDp);
        GradientDrawable sh = new GradientDrawable();
        sh.setColor(shadow);
        sh.setCornerRadius(dp(c, 2));
        GradientDrawable body = new GradientDrawable();
        body.setColor(fill);
        body.setStroke(Math.max(2, dp(c, 2)), stroke);
        body.setCornerRadius(dp(c, 2));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{sh, body});
        ld.setLayerInset(0, off, off, 0, 0);
        ld.setLayerInset(1, 0, 0, off, off);
        return ld;
    }

    static int dark(int color, float f) {
        int r = (int) (Color.red(color) * f), g = (int) (Color.green(color) * f), b = (int) (Color.blue(color) * f);
        return Color.argb(255, r, g, b);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Fond d'un bouton : normal / pressé (rose de sélection). */
    static Drawable button(Context c, int stroke) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, panel(c, SELECT, PINK, dark(PINK, 0.45f), 3));
        s.addState(new int[]{}, panel(c, PANEL_ALT, stroke, dark(stroke, 0.45f), 3));
        return s;
    }

    /** Fond d'une case du tiroir : transparent, rose de sélection quand on appuie. */
    static Drawable cell(Context c) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(withAlpha(SELECT, 200));
        pressed.setStroke(Math.max(2, dp(c, 1)), CYAN);
        pressed.setCornerRadius(dp(c, 3));
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{}, new GradientDrawable());
        return s;
    }
}
