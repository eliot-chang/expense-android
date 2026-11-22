package com.eliot.accountbook;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class MaterialIcons {
    enum Style {
        SYMBOLS_OUTLINED("symbols_outlined", "Symbols · 外框", "ttf"),
        SYMBOLS_ROUNDED("symbols_rounded", "Symbols · 圓角", "ttf"),
        SYMBOLS_SHARP("symbols_sharp", "Symbols · 銳角", "ttf"),
        CLASSIC_FILLED("classic_filled", "Icons · 實心", "ttf"),
        CLASSIC_OUTLINED("classic_outlined", "Icons · 外框", "otf"),
        CLASSIC_ROUNDED("classic_rounded", "Icons · 圓角", "otf"),
        CLASSIC_SHARP("classic_sharp", "Icons · 銳角", "otf"),
        CLASSIC_TWO_TONE("classic_two_tone", "Icons · 雙色", "otf");

        final String key;
        final String label;
        final String extension;

        Style(String key, String label, String extension) {
            this.key = key;
            this.label = label;
            this.extension = extension;
        }
    }

    static final class Icon {
        final String key;
        final String name;
        final String glyph;

        Icon(String key, String name, int codePoint) {
            this.key = key;
            this.name = name.replace('_', ' ');
            this.glyph = new String(Character.toChars(codePoint));
        }
    }

    private final AssetManager assets;
    private final Map<Style, Map<String, Icon>> catalogs = new EnumMap<>(Style.class);
    private final Map<Style, Typeface> fonts = new EnumMap<>(Style.class);

    MaterialIcons(Context context) {
        assets = context.getAssets();
    }

    Style styleOf(String iconKey) {
        int separator = iconKey.indexOf(':');
        if (separator > 0) {
            String key = iconKey.substring(0, separator);
            for (Style style : Style.values()) {
                if (style.key.equals(key)) return style;
            }
        }
        return Style.SYMBOLS_OUTLINED;
    }

    String nameOf(String iconKey) {
        Icon icon = catalog(styleOf(iconKey)).get(iconKey);
        return icon == null ? "label" : icon.name;
    }

    List<Icon> search(Style style, String query, String current) {
        String normalized = query.trim().toLowerCase(Locale.ROOT).replace('_', ' ');
        String[] terms = normalized.isEmpty() ? new String[0] : normalized.split("\\s+");
        Map<String, Icon> matches = new LinkedHashMap<>();
        Map<String, Icon> catalog = catalog(style);
        for (Icon icon : catalog.values()) {
            boolean matchesAll = true;
            for (String term : terms) {
                if (!icon.name.contains(term)) {
                    matchesAll = false;
                    break;
                }
            }
            if (matchesAll && (!matches.containsKey(icon.glyph) || icon.key.equals(current)
                    || icon.name.equals(normalized) && !matches.get(icon.glyph).key.equals(current))) {
                matches.put(icon.glyph, icon);
            }
        }
        List<Icon> result = new ArrayList<>();
        if (normalized.isEmpty()) {
            addFeatured(result, matches, catalog.get(current));
            for (String name : Category.commonSymbols()) {
                addFeatured(result, matches, catalog.get(style.key + ":" + name));
            }
        }
        result.addAll(matches.values());
        return result;
    }

    private void addFeatured(List<Icon> result, Map<String, Icon> remaining, Icon icon) {
        if (icon != null && remaining.remove(icon.glyph) != null) result.add(icon);
    }

    Drawable drawable(String iconKey, int color, int size) {
        Style style = styleOf(iconKey);
        Icon icon = catalog(style).get(iconKey);
        if (icon == null) {
            style = Style.SYMBOLS_OUTLINED;
            icon = catalog(style).get(Category.DEFAULT_ICON);
        }
        return new Glyph(icon.glyph, typeface(style), color, size, style == Style.CLASSIC_TWO_TONE);
    }

    private Typeface typeface(Style style) {
        Typeface font = fonts.get(style);
        if (font == null) {
            font = Typeface.createFromAsset(assets, "material/" + style.key + "." + style.extension);
            fonts.put(style, font);
        }
        return font;
    }

    private Map<String, Icon> catalog(Style style) {
        Map<String, Icon> catalog = catalogs.get(style);
        if (catalog != null) return catalog;
        catalog = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                assets.open("material/" + style.key + ".codepoints"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int separator = line.indexOf(' ');
                String name = line.substring(0, separator);
                int codePoint = Integer.parseInt(line.substring(separator + 1), 16);
                String key = style.key + ":" + name;
                if (catalog.containsKey(key)) key += "@" + Integer.toHexString(codePoint);
                catalog.put(key, new Icon(key, name, codePoint));
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Missing Material icon catalog: " + style.key, failure);
        }
        catalog = Collections.unmodifiableMap(catalog);
        catalogs.put(style, catalog);
        return catalog;
    }

    private static final class Glyph extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final String glyph;
        private final int size;
        private final Paint layerTint;

        Glyph(String glyph, Typeface font, int color, int size, boolean twoTone) {
            this.glyph = glyph;
            this.size = size;
            paint.setTypeface(font);
            paint.setColor(color);
            layerTint = twoTone ? new Paint() : null;
            if (layerTint != null) {
                layerTint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            }
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override
        public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            paint.setTextSize(Math.min(bounds.width(), bounds.height()));
            float baseline = bounds.exactCenterY() - (paint.ascent() + paint.descent()) / 2;
            if (layerTint == null) {
                canvas.drawText(glyph, bounds.exactCenterX(), baseline, paint);
            } else {
                int layer = canvas.saveLayer(bounds.left, bounds.top, bounds.right, bounds.bottom, layerTint);
                canvas.drawText(glyph, bounds.exactCenterX(), baseline, paint);
                canvas.restoreToCount(layer);
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    }
}
