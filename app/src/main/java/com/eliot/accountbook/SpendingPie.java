package com.eliot.accountbook;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.function.IntConsumer;

final class SpendingPie extends View {
    private final List<Float> sweeps;
    private final List<Integer> colors;
    private final IntConsumer onSlice;
    private final int holeColor;
    private final int dividerColor;
    private final int labelColor;
    private final int valueColor;
    private final String centerLabel;
    private final String centerValue;
    private final float density;
    private int selected;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();

    SpendingPie(Context context, List<Float> sweeps, List<Integer> colors,
                int holeColor, int labelColor, int valueColor,
                String centerLabel, String centerValue, IntConsumer onSlice) {
        super(context);
        this.sweeps = sweeps;
        this.colors = colors;
        this.holeColor = holeColor;
        this.dividerColor = holeColor;
        this.labelColor = labelColor;
        this.valueColor = valueColor;
        this.centerLabel = centerLabel == null ? "" : centerLabel;
        this.centerValue = centerValue == null ? "" : centerValue;
        this.onSlice = onSlice;
        density = getResources().getDisplayMetrics().density;
        paint.setStrokeWidth(2f * density);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFontFeatureSettings("tnum");
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            double dx = event.getX() - bounds.centerX();
            double dy = event.getY() - bounds.centerY();
            double radius = bounds.width() / 2.0;
            double distSq = dx * dx + dy * dy;
            if (distSq > radius * radius || distSq < (radius * 0.35) * (radius * 0.35)) return false;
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
        float radius = Math.min(getWidth(), getHeight()) * .46f;
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        bounds.set(x - radius, y - radius, x + radius, y + radius);
        paint.setStyle(Paint.Style.FILL);
        float start = -90f;
        for (int i = 0; i < sweeps.size(); i++) {
            paint.setColor(colors.get(i));
            float sweep = sweeps.get(i);
            canvas.drawArc(bounds, start, sweep, true, paint);
            start += sweep;
        }
        if (sweeps.size() >= 2) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(dividerColor);
            start = -90f;
            for (float sweep : sweeps) {
                double angle = Math.toRadians(start);
                canvas.drawLine(x, y, x + (radius + density) * (float) Math.cos(angle),
                        y + (radius + density) * (float) Math.sin(angle), paint);
                start += sweep;
            }
        }

        // Clean inner donut cutout with centered summary.
        float innerRadius = radius * 0.60f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(holeColor);
        canvas.drawCircle(x, y, innerRadius, paint);

        if (!centerValue.isEmpty()) {
            float maxTextWidth = innerRadius * 1.68f;
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            textPaint.setColor(labelColor);
            textPaint.setTextSize(11.5f * density);
            canvas.drawText(centerLabel, x, y - 6f * density, textPaint);

            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setColor(valueColor);
            float valueSize = 16.5f * density;
            textPaint.setTextSize(valueSize);
            float measured = textPaint.measureText(centerValue);
            if (measured > maxTextWidth && measured > 0) {
                valueSize = Math.max(10f * density, valueSize * (maxTextWidth / measured));
                textPaint.setTextSize(valueSize);
            }
            canvas.drawText(centerValue, x, y + valueSize * 0.92f, textPaint);
        }
    }
}
