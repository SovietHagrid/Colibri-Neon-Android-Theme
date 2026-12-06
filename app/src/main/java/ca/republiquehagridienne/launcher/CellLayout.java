package ca.republiquehagridienne.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

/** Une page de grille : chaque enfant occupe un rectangle de cellules (x, y, sx, sy). */
final class CellLayout extends ViewGroup {
    static final class LP extends ViewGroup.LayoutParams {
        int x, y, sx, sy;

        LP(int x, int y, int sx, int sy) {
            super(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            this.x = x;
            this.y = y;
            this.sx = sx;
            this.sy = sy;
        }
    }

    private final int cols, rows;
    private float cellW, cellH;
    private final Paint hl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hlRect = new RectF();
    private boolean showHl;

    CellLayout(Context c, int cols, int rows) {
        super(c);
        this.cols = cols;
        this.rows = rows;
        setWillNotDraw(false);
    }

    int cols() { return cols; }
    int rows() { return rows; }
    float cellW() { return cellW; }
    float cellH() { return cellH; }

    private void computeCells(int w, int h) {
        cellW = (w - getPaddingLeft() - getPaddingRight()) / (float) cols;
        cellH = (h - getPaddingTop() - getPaddingBottom()) / (float) rows;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        computeCells(w, h);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LP lp = (LP) v.getLayoutParams();
            v.measure(MeasureSpec.makeMeasureSpec((int) (lp.sx * cellW), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec((int) (lp.sy * cellH), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        computeCells(r - l, b - t);
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            LP lp = (LP) v.getLayoutParams();
            int left = getPaddingLeft() + Math.round(lp.x * cellW);
            int top = getPaddingTop() + Math.round(lp.y * cellH);
            v.layout(left, top, left + Math.round(lp.sx * cellW), top + Math.round(lp.sy * cellH));
        }
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LP; }

    @Override
    protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LP(0, 0, 1, 1); }

    @Override
    protected ViewGroup.LayoutParams generateDefaultLayoutParams() { return new LP(0, 0, 1, 1); }

    boolean isFree(int x, int y, int sx, int sy, View ignore) {
        if (x < 0 || y < 0 || sx < 1 || sy < 1 || x + sx > cols || y + sy > rows) return false;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v == ignore) continue;
            LP lp = (LP) v.getLayoutParams();
            boolean overlapX = x < lp.x + lp.sx && lp.x < x + sx;
            boolean overlapY = y < lp.y + lp.sy && lp.y < y + sy;
            if (overlapX && overlapY) return false;
        }
        return true;
    }

    int[] firstFree(int sx, int sy) {
        for (int cy = 0; cy + sy <= rows; cy++) {
            for (int cx = 0; cx + sx <= cols; cx++) {
                if (isFree(cx, cy, sx, sy, null)) return new int[]{cx, cy};
            }
        }
        return null;
    }

    int[] nearestFree(int x, int y, int sx, int sy) {
        int[] best = null;
        long bestD = Long.MAX_VALUE;
        for (int cy = 0; cy + sy <= rows; cy++) {
            for (int cx = 0; cx + sx <= cols; cx++) {
                if (!isFree(cx, cy, sx, sy, null)) continue;
                long d = (long) (cx - x) * (cx - x) + (long) (cy - y) * (cy - y);
                if (d < bestD) { bestD = d; best = new int[]{cx, cy}; }
            }
        }
        return best;
    }

    /** Cellule (coin haut-gauche) correspondant à un point local, bornée à la grille. */
    int[] cellFor(float px, float py, int sx, int sy) {
        if (cellW <= 0 || cellH <= 0) return new int[]{0, 0};
        int x = Math.round((px - getPaddingLeft()) / cellW);
        int y = Math.round((py - getPaddingTop()) / cellH);
        x = Math.max(0, Math.min(x, cols - sx));
        y = Math.max(0, Math.min(y, rows - sy));
        return new int[]{x, y};
    }

    View childAtPoint(float px, float py) {
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View v = getChildAt(i);
            if (v.getVisibility() == VISIBLE && px >= v.getLeft() && px < v.getRight()
                    && py >= v.getTop() && py < v.getBottom()) return v;
        }
        return null;
    }

    boolean isEmpty() { return getChildCount() == 0; }

    void showHighlight(int x, int y, int sx, int sy, boolean valid) {
        float inset = Theme.dp(getContext(), 3);
        float left = getPaddingLeft() + x * cellW + inset;
        float top = getPaddingTop() + y * cellH + inset;
        hlRect.set(left, top, left + sx * cellW - 2 * inset, top + sy * cellH - 2 * inset);
        hl.setColor(valid ? Theme.CYAN : Theme.RED);
        showHl = true;
        invalidate();
    }

    void clearHighlight() {
        if (showHl) {
            showHl = false;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!showHl) return;
        float r = Theme.dp(getContext(), 4);
        hl.setStyle(Paint.Style.FILL);
        int base = hl.getColor();
        hl.setColor(Theme.withAlpha(base, 40));
        canvas.drawRoundRect(hlRect, r, r, hl);
        hl.setColor(base);
        hl.setStyle(Paint.Style.STROKE);
        hl.setStrokeWidth(Theme.dp(getContext(), 2));
        canvas.drawRoundRect(hlRect, r, r, hl);
    }
}
