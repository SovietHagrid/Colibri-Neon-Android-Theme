package ca.republiquehagridienne.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Indicateur de page : petits carrés pixel, le courant en cyan avec ombre rose. */
final class PageDots extends View {
    private final Paint p = new Paint();
    private int count = 1;
    private float position;

    PageDots(Context c) {
        super(c);
        p.setAntiAlias(false);
    }

    void setCount(int n) {
        count = Math.max(1, n);
        invalidate();
    }

    void setPosition(float pos) {
        position = pos;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float size = Theme.dp(c, 8), gap = Theme.dp(c, 8);
        float total = count * size + (count - 1) * gap;
        float x0 = (getWidth() - total) / 2f;
        float y = (getHeight() - size) / 2f;
        int active = Math.round(position);
        for (int i = 0; i < count; i++) {
            float x = x0 + i * (size + gap);
            if (i == active) {
                p.setColor(Theme.PINK);
                canvas.drawRect(x + 2, y + 2, x + size + 2, y + size + 2, p);
                p.setColor(Theme.CYAN);
            } else {
                p.setColor(Theme.withAlpha(Theme.DIM, 130));
            }
            canvas.drawRect(x, y, x + size, y + size, p);
        }
    }
}
