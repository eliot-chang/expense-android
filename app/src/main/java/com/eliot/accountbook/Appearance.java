package com.eliot.accountbook;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

final class Appearance {
    enum Palette {
        GRAPHITE("石墨香檳", R.style.AppTheme),
        IVORY("象牙黃銅", R.style.AppThemeIvory),
        ROSE("石墨玫瑰銅", R.style.AppThemeRose);

        final String label;
        final int style;

        Palette(String label, int style) {
            this.label = label;
            this.style = style;
        }
    }

    enum Launcher {
        GRAPHITE("石墨金幣", ".GraphiteLauncher", R.mipmap.ic_launcher),
        COLORFUL("彩色圓餅", ".ColorfulLauncher", R.mipmap.ic_launcher_colorful);

        final String label;
        final String alias;
        final int icon;

        Launcher(String label, String alias, int icon) {
            this.label = label;
            this.alias = alias;
            this.icon = icon;
        }

        ComponentName component(Context context) {
            return new ComponentName(context, context.getPackageName() + alias);
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("appearance", Context.MODE_PRIVATE);
    }

    static Palette palette(Context context) {
        String key = preferences(context).getString("palette", "");
        for (Palette palette : Palette.values()) {
            if (palette.name().equals(key)) return palette;
        }
        return Palette.GRAPHITE;
    }

    static void setPalette(Context context, Palette selected) {
        preferences(context).edit().putString("palette", selected.name()).apply();
    }

    static boolean takeAppearanceReturn(Context context) {
        SharedPreferences preferences = preferences(context);
        if (!preferences.getBoolean("returnToAppearance", false)) return false;
        preferences.edit().remove("returnToAppearance").apply();
        return true;
    }

    static Launcher launcher(Context context) {
        return context.getPackageManager().getComponentEnabledSetting(Launcher.COLORFUL.component(context))
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ? Launcher.COLORFUL : Launcher.GRAPHITE;
    }

    static void setLauncher(Context context, Launcher selected) {
        SharedPreferences prefs = preferences(context);
        prefs.edit().putBoolean("returnToAppearance", true).commit();
        PackageManager manager = context.getPackageManager();
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                List<PackageManager.ComponentEnabledSetting> settings = new ArrayList<>();
                for (Launcher option : Launcher.values()) {
                    settings.add(new PackageManager.ComponentEnabledSetting(option.component(context),
                            option == selected ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                    : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP));
                }
                manager.setComponentEnabledSettings(settings);
            } else {
                manager.setComponentEnabledSetting(selected.component(context), PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP);
                for (Launcher option : Launcher.values()) {
                    if (option != selected) manager.setComponentEnabledSetting(option.component(context),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
                }
            }
        } catch (RuntimeException failure) {
            prefs.edit().remove("returnToAppearance").apply();
            throw failure;
        }
    }
}
