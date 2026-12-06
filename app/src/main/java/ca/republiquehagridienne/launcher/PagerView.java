package ca.republiquehagridienne.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import java.util.List;

/** Conteneur de pages qui glissent horizontalement (sans AndroidX). */
final class PagerView extends ViewGroup {
    interface Listener {
        void onScroll(float position);
        void onPageSelected(int page);
    }

    private Listener listener;
    private int current;
    private final int touchSlop;
    private final int minFling;
    private float downX, downY, lastX;
    private boolean dragging;
    private boolean vLock; // geste vertical : le pager ne prend plus la main
    private VelocityTracker vt;
    private ValueAnimator anim;

    PagerView(Context c) {
        super(c);
        ViewConfiguration vc = ViewConfiguration.get(c);
        touchSlop = vc.getScaledTouchSlop();
        minFling = Theme.dp(c, 300);
    }

    void setListener(Listener l) { listener = l; }

    void setPages(List<View> pages, int startPage) {
        if (anim != null) anim.cancel();
        removeAllViews();
        for (int i = 0; i < pages.size(); i++) addView(pages.get(i));
        current = Math.max(0, Math.min(startPage, Math.max(0, pages.size() - 1)));
        scrollTo(current * getWidth(), 0);
        if (listener != null) {
            listener.onScroll(current);
            listener.onPageSelected(current);
        }
    }

    void addPage(View v) {
        addView(v);
        requestLayout();
    }

    int getPageCount() { return getChildCount(); }

    int getCurrentPage() { return current; }

    View getPage(int i) { return getChildAt(i); }

    void setCurrentPage(int page, boolean animate) { snapTo(page, animate); }

    private void snapTo(int page, boolean animate) {
        int n = getChildCount();
        if (n == 0) return;
        page = Math.max(0, Math.min(page, n - 1));
        boolean changed = page != current;
        current = page;
        int target = page * getWidth();
        if (anim != null) anim.cancel();
        if (!animate || getWidth() == 0) {
            scrollTo(target, 0);
        } else {
            anim = ValueAnimator.ofInt(getScrollX(), target);
            anim.setDuration(240);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                public void onAnimationUpdate(ValueAnimator a) {
                    scrollTo((Integer) a.getAnimatedValue(), 0);
                }
            });
            anim.start();
        }
        if (changed && listener != null) listener.onPageSelected(page);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(i * w, 0, (i + 1) * w, h);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (anim != null) anim.cancel();
        scrollTo(current * w, 0);
    }

    @Override
    protected void onScrollChanged(int l, int t, int ol, int ot) {
        super.onScrollChanged(l, t, ol, ot);
        if (listener != null && getWidth() > 0) listener.onScroll(l / (float) getWidth());
    }

    /** Vrai si le pager est immobile, exactement sur une page. */
    boolean isSettled() {
        if (dragging) return false;
        if (anim != null && anim.isRunning()) return false;
        int w = getWidth();
        return w <= 0 || getScrollX() % w == 0;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE && dragging) return true;
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(ev);
        switch (a) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = ev.getX();
                downY = ev.getY();
                vLock = false;
                dragging = anim != null && anim.isRunning();
                if (anim != null) anim.cancel();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!dragging && !vLock) {
                    float adx = Math.abs(dx), ady = Math.abs(dy);
                    if (Math.max(adx, ady) > touchSlop * 1.5f) {
                        if (adx > ady * 2.0f) {
                            dragging = true;
                            lastX = ev.getX();
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        } else {
                            vLock = true; // plutôt vertical : on laisse passer (ouvrir le tiroir)
                        }
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (vt != null) { vt.recycle(); vt = null; }
                break;
            default:
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (vt == null) vt = VelocityTracker.obtain();
        vt.addMovement(ev);
        int n = getChildCount();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = ev.getX();
                downY = ev.getY();
                vLock = false;
                if (anim != null) anim.cancel();
                return true;
            case MotionEvent.ACTION_MOVE:
                float x = ev.getX();
                if (!dragging && !vLock) {
                    float adx = Math.abs(x - downX), ady = Math.abs(ev.getY() - downY);
                    if (Math.max(adx, ady) > touchSlop * 1.5f) {
                        if (adx > ady * 2.0f) { dragging = true; lastX = x; }
                        else vLock = true;
                    }
                }
                if (dragging) {
                    float dx = lastX - x;
                    lastX = x;
                    float nx = getScrollX() + dx;
                    float max = (n - 1) * getWidth();
                    if (nx < 0 || nx > max) nx = getScrollX() + dx * 0.35f;
                    scrollTo(Math.round(nx), 0);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getWidth() > 0 && n > 0) {
                    vt.computeCurrentVelocity(1000);
                    float vx = vt.getXVelocity();
                    float pos = getScrollX() / (float) getWidth();
                    int target;
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(vx) > minFling) {
                        target = vx < 0 ? (int) Math.floor(pos) + 1 : (int) Math.ceil(pos) - 1;
                    } else {
                        target = Math.round(pos);
                    }
                    snapTo(target, true);
                }
                dragging = false;
                if (vt != null) { vt.recycle(); vt = null; }
                return true;
            default:
                return true;
        }
    }
}
