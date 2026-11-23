package com.eliot.accountbook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.function.IntConsumer;

final class SpendingPie extends View {
    private final List<Float> sweeps;
    private final List<Integer> colors;
    private final IntConsumer onSlice;
    private final int dividerColor;
    private int selected;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    SpendingPie(Context context, List<Float> sweeps, List<Integer> colors, IntConsumer onSlice) {
        super(context);
        this.sweeps = sweeps;
        this.colors = colors;
        this.onSlice = onSlice;
        dividerColor = context.getColor(R.color.spending_pie_divider);
        paint.setStrokeWidth(getResources().getDisplayMetrics().density);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            double dx = event.getX() - bounds.centerX();
            double dy = event.getY() - bounds.centerY();
            if (dx * dx + dy * dy > bounds.width() * bounds.width() / 4) return false;
            double angle = (Math.toDegrees(Math.atan2(dy, dx)) + 450) % 360;
            for (int i = 0; i < sweeps.size(); i++) {
                angle -= sweeps.get(i);
                if (angle < 0 || i == sweeps.size() - 1) {
                    selected = i;
                    performClick();
                    return true;
                }
            }
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        onSlice.accept(selected);
        return true;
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
        if (sweeps.size() < 2) return;

        paint.setColor(dividerColor);
        start = -90f;
        for (float sweep : sweeps) {
            double angle = Math.toRadians(start);
            canvas.drawLine(x, y, x + radius * (float) Math.cos(angle),
                    y + radius * (float) Math.sin(angle), paint);
            start += sweep;
        }
    }
}
