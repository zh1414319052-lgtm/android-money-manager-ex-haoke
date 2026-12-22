/*
 * Copyright (C) 2026 Haoke Community Optimization (based on Android Money Manager Ex)
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 */
package com.money.manager.ex.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;
import android.text.TextUtils;

import androidx.preference.PreferenceManager;

import com.money.manager.ex.R;

import java.util.Locale;

/**
 * Resolves and applies the application UI locale strictly from the first entry of
 * the OS preferred language list when no explicit user override is saved:
 * - primary language subtag == "zh" (any Chinese script/region variant) -> Simplified Chinese (zh-CN)
 * - "en" or any other language -> English (en-US)
 */
public final class HaokeLocaleHelper {

    private static final String PREF_LOCALE_KEY = "preflocale";

    private HaokeLocaleHelper() {
    }

    /**
     * Reads only the first entry of the real system preferred language list,
     * unaffected by in-app locale overrides.
     */
    public static Locale getSystemPrimaryLocale() {
        Configuration sysConfig = Resources.getSystem().getConfiguration();
        Locale primary = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            LocaleList locales = sysConfig.getLocales();
            if (locales != null && !locales.isEmpty()) {
                primary = locales.get(0);
            }
        } else {
            //noinspection deprecation
            primary = sysConfig.locale;
        }
        return primary != null ? primary : Locale.US;
    }

    /**
     * Maps any raw language tag or Locale according to the strict primary-language rule:
     * zh* -> zh-CN (Simplified Chinese); en* or anything else -> en-US (English).
     */
    public static Locale mapPrimaryLocale(Locale primary) {
        if (primary == null) {
            return Locale.US;
        }
        String language = primary.getLanguage();
        if (language != null && language.trim().toLowerCase(Locale.ROOT).equals("zh")) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return Locale.US;
    }

    /**
     * Resolves the effective application locale without persisting auto-detected OS locales.
     */
    public static Locale resolveEffectiveLocale(Context context) {
        String prefValue = readSavedLanguagePreference(context);
        return resolveEffectiveLocaleFromPref(prefValue);
    }

    public static Locale resolveEffectiveLocaleFromPref(String languagePref) {
        if (!TextUtils.isEmpty(languagePref)) {
            String trimmed = languagePref.trim();
            if (!trimmed.isEmpty() && !trimmed.equalsIgnoreCase("default")) {
                String normalized = trimmed.replace('-', '_');
                String[] parts = normalized.split("_");
                if (parts.length >= 3) {
                    return new Locale(parts[0], parts[1], parts[2]);
                } else if (parts.length == 2) {
                    return new Locale(parts[0], parts[1]);
                } else if (parts.length == 1) {
                    return new Locale(parts[0]);
                }
            }
        }
        return mapPrimaryLocale(getSystemPrimaryLocale());
    }

    private static String readSavedLanguagePreference(Context context) {
        if (context == null) {
            return "";
        }
        try {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
            String key = PREF_LOCALE_KEY;
            try {
                key = context.getString(R.string.pref_locale);
            } catch (Exception ignored) {
                // Fallback to literal key during very early attachBaseContext
            }
            String value = prefs.getString(key, "");
            return value != null ? value : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    /**
     * Wraps a base Context with a single-entry LocaleList so Android resource resolution
     * never falls through to secondary system locales (e.g. [en-US, zh-CN] stays English).
     */
    public static Context wrap(Context base) {
        if (base == null) {
            return null;
        }
        Locale target = resolveEffectiveLocale(base);
        Locale.setDefault(target);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            LocaleList singleList = new LocaleList(target);
            LocaleList.setDefault(singleList);
            config.setLocales(singleList);
        } else {
            //noinspection deprecation
            config.setLocale(target);
        }
        return base.createConfigurationContext(config);
    }

    /**
     * Applies the resolved locale to an existing Context's Resources in place.
     */
    public static Locale applyToContext(Context context, String languagePref) {
        Locale target = resolveEffectiveLocaleFromPref(languagePref);
        Locale.setDefault(target);
        if (context != null) {
            Resources resources = context.getResources();
            Configuration config = new Configuration(resources.getConfiguration());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                LocaleList singleList = new LocaleList(target);
                LocaleList.setDefault(singleList);
                config.setLocales(singleList);
            } else {
                //noinspection deprecation
                config.setLocale(target);
            }
            //noinspection deprecation
            resources.updateConfiguration(config, resources.getDisplayMetrics());
        }
        return target;
    }
}
