/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.os.profiling.anomaly.util;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.PersistableBundle;

/** Utility methods for safely extracting data containing variable types from PersistableBundle. */
@Hide
@SuppressWarnings("deprecation")
public final class BundleUtils {
    private BundleUtils() {}

    /** Safely extracts a long parameter from a bundle, coercing Number or String types. */
    public static long getAsLong(
            @Nullable PersistableBundle bundle, @NonNull String key, long defaultValue) {
        if (bundle == null) return defaultValue;
        Object val = bundle.get(key);
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        if (val instanceof String) {
            String strVal = ((String) val).trim();
            try {
                return Long.parseLong(strVal);
            } catch (NumberFormatException ignored) {
                // If direct parse fails, try Double to absorb decimals safely.
            }
            Double d = parseFiniteDouble(strVal);
            if (d != null) {
                return d.longValue();
            }
        }
        return defaultValue;
    }

    /** Safely extracts a double parameter from a bundle, coercing Number or String types. */
    public static double getAsDouble(
            @Nullable PersistableBundle bundle, @NonNull String key, double defaultValue) {
        if (bundle == null) return defaultValue;
        Object val = bundle.get(key);
        if (val instanceof Number) {
            return ((Number) val).doubleValue();
        }
        if (val instanceof String) {
            Double d = parseFiniteDouble((String) val);
            if (d != null) {
                return d.doubleValue();
            }
        }
        return defaultValue;
    }

    /** Safely extracts an int parameter from a bundle, coercing Number or String types. */
    public static int getAsInt(
            @Nullable PersistableBundle bundle, @NonNull String key, int defaultValue) {
        if (bundle == null) return defaultValue;
        Object val = bundle.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            String strVal = ((String) val).trim();
            try {
                return Integer.parseInt(strVal);
            } catch (NumberFormatException ignored) {
                // If direct parse fails, try Double to absorb decimals safely.
            }
            Double d = parseFiniteDouble(strVal);
            if (d != null) {
                return d.intValue();
            }
        }
        return defaultValue;
    }

    @Nullable
    private static Double parseFiniteDouble(@Nullable String str) {
        if (str == null) return null;
        try {
            double d = Double.parseDouble(str.trim());
            return Double.isFinite(d) ? d : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
