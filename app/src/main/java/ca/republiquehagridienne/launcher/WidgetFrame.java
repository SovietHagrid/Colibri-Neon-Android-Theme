package ca.republiquehagridienne.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * Enveloppe d'un widget : détecte l'appui long (que le widget consommerait sinon)
 * pour démarrer le glisser-déposer.
 */
final class WidgetFrame extends FrameLayout {
    interface LongPressListener { boolean onLongPress(); }
    interface SizeListener { void onSize(int w, int h); }

    private final Handler h = new Handler(Looper.getMainLooper());
    private final int slop;
    private float dx, dy;
    private boolean fired;
    private LongPressListener lpl;
    private SizeListener sl;

    private final Runnable fire = new Runnable() {
        public void run() {
            // on ne prend la main que si le glisser-déposer a vraiment démarré
            fired = lpl != null && lpl.onLongPress();
        }
    };

    WidgetFrame(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    void setLongPressListener(LongPressListener l) { lpl = l; }
    void setSizeListener(SizeListener l) { sl = l; }

    @Override
    protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        if (sl != null && w > 0 && hh > 0) sl.onSize(w, hh);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                fired = false;
                dx = ev.getRawX();
                dy = ev.getRawY();
                h.removeCallbacks(fire);
                h.postDelayed(fire, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(ev.getRawX() - dx) > slop || Math.abs(ev.getRawY() - dy) > slop) {
                    h.removeCallbacks(fire);
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(fire);
                break;
            default:
                break;
        }
        return fired;
    }
}
