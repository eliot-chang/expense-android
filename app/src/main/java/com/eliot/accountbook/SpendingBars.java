package com.eliot.accountbook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.function.IntConsumer;

final class SpendingBars extends View {
    private final double[] values;
    private final String[] labels;
    private final double low;
    private final double high;
    private final double step;
    private final int ink;
    private final int grid;
    private final int bar;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final NumberFormat numbers = NumberFormat.getNumberInstance(Locale.TAIWAN);
    private final IntConsumer selection;
    private float left;
    private float column;
    private int selected = -1;

    SpendingBars(Context context, double[] values, String[] labels, String description,
                 int ink, int grid, int bar, IntConsumer selection) {
        super(context);
        this.values = values;
        this.labels = labels;
        this.ink = ink;
        this.grid = grid;
        this.bar = bar;
        this.selection = selection;
        density = getResources().getDisplayMetrics().density;
        double minimum = 0;
        double maximum = 0;
        for (int i = 0; i < values.length; i++) {
            minimum = Math.min(minimum, values[i]);
            maximum = Math.max(maximum, values[i]);
        }
        step = roundedStep(Math.max(4, maximum - minimum) / 4);
        low = Math.floor(minimum / step) * step;
        high = Math.max(low + step, Math.ceil(maximum / step) * step);
        numbers.setMaximumFractionDigits(2);
        setContentDescription(description);
        setClickable(true);
        setFocusable(true);
    }

    private static double roundedStep(double value) {
        double magnitude = Math.pow(10, Math.floor(Math.log10(value)));
        double ratio = value / magnitude;
        return (ratio <= 1 ? 1 : ratio <= 2 ? 2 : ratio <= 5 ? 5 : 10) * magnitude;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setTextSize(11 * density);
        left = Math.max(paint.measureText(numbers.format(low)), paint.measureText(numbers.format(high))) + 9 * density;
        float right = getWidth() - 8 * density;
        float top = 12 * density;
        float bottom = getHeight() - 26 * density;
        column = Math.max(0, right - left) / values.length;
        for (double tick = low; tick <= high + step * .001; tick += step) {
            float y = y(tick, top, bottom);
            paint.setColor(grid);
            canvas.drawLine(left, y, right, y, paint);
            paint.setColor(ink);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(numbers.format(tick), left - 5 * density, y + 4 * density, paint);
        }
        float maxLabelWidth = 0;
        for (String label : labels) maxLabelWidth = Math.max(maxLabelWidth, paint.measureText(label));
        int labelStep = Math.max(1, (int) Math.ceil((maxLabelWidth + 8 * density) / Math.max(1, column)));
        for (int i = 0; i < values.length; i++) {
            float x = left + (i + .5f) * column;
            float y = y(values[i], top, bottom);
            float zero = y(0, top, bottom);
            paint.setColor(bar);
            paint.setAlpha(selected < 0 || selected == i ? 255 : 95);
            canvas.drawRect(x - column * .34f, Math.min(y, zero), x + column * .34f, Math.max(y, zero), paint);
            paint.setAlpha(255);
            int last = values.length - 1;
            if (i == 0 || i == last || (i % labelStep == 0 && last - i >= labelStep)) {
                paint.setColor(ink);
                paint.setTextAlign(Paint.Align.CENTER);
                float half = paint.measureText(labels[i]) / 2;
                float labelX = Math.max(left + half, Math.min(right - half, x));
                canvas.drawText(labels[i], labelX, bottom + 17 * density, paint);
            }
        }
    }

    private float y(double value, float top, float bottom) {
        return bottom - (float) ((value - low) / (high - low)) * (bottom - top);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && column > 0) {
            selected = Math.max(0, Math.min(values.length - 1, (int) ((event.getX() - left) / column)));
            performClick();
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (selected < 0) selected = 0;
        selection.accept(selected);
        return true;
    }
}
