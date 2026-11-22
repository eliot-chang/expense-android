package com.eliot.accountbook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.util.List;

final class SpendingPie extends View {
    private final List<Float> sweeps;
    private final List<Integer> colors;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    SpendingPie(Context context, List<Float> sweeps, List<Integer> colors) {
        super(context);
        this.sweeps = sweeps;
        this.colors = colors;
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float radius = Math.min(getWidth(), getHeight()) * .47f;
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        float start = -90f;
        for (int i = 0; i < sweeps.size(); i++) {
            paint.setColor(colors.get(i));
            float sweep = sweeps.get(i);
            canvas.drawArc(bounds, start, sweep, true, paint);
            start += sweep;
        }
    }
}
