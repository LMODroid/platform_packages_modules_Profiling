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

package com.android.os.profiling.anomaly.engine;

import android.annotation.Hide;
import android.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/** Utility methods for working with collections inside the AST. */
@Hide
final class CollectionUtils {

    private CollectionUtils() {
        // Prevent instantiation
    }

    /**
     * Casts or converts various collection types (including primitive arrays) to a List for uniform
     * evaluation in the AST.
     *
     * @param collection The raw object from a SignalCollector or AST evaluation.
     * @return A List. Returns null if the collection is null or an unrecognized scalar.
     */
    @SuppressWarnings("MixedMutabilityReturnType") // AST nodes only perform read-only operations.
    @Nullable
    public static List<?> asList(@Nullable Object collection) {
        if (collection == null) return null;
        if (collection instanceof List<?>) return (List<?>) collection;

        if (collection instanceof Collection<?> c) {
            return new ArrayList<>(c);
        }

        if (collection instanceof Iterable<?> iter) {
            List<Object> list = new ArrayList<>();
            for (Object o : iter) {
                list.add(o);
            }
            return list;
        }

        if (collection instanceof Object[] arr) {
            return Arrays.asList(arr);
        }

        if (collection instanceof int[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (int v : arr) list.add(v);
            return list;
        }
        if (collection instanceof long[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (long v : arr) list.add(v);
            return list;
        }
        if (collection instanceof double[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (double v : arr) list.add(v);
            return list;
        }
        if (collection instanceof float[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (float v : arr) list.add(v);
            return list;
        }
        if (collection instanceof boolean[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (boolean v : arr) list.add(v);
            return list;
        }
        if (collection instanceof byte[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (byte v : arr) list.add(v);
            return list;
        }
        if (collection instanceof short[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (short v : arr) list.add(v);
            return list;
        }
        if (collection instanceof char[] arr) {
            List<Object> list = new ArrayList<>(arr.length);
            for (char v : arr) list.add(v);
            return list;
        }

        return null;
    }

    /**
     * Safely compares two objects, preserving 64-bit precision for integral numbers, and coercing
     * to double for floating point comparisons.
     */
    public static boolean safeEquals(@Nullable Object a, @Nullable Object b) {
        if (a instanceof Number aNum && b instanceof Number bNum) {
            if ((a instanceof Integer
                            || a instanceof Long
                            || a instanceof Byte
                            || a instanceof Short)
                    && (b instanceof Integer
                            || b instanceof Long
                            || b instanceof Byte
                            || b instanceof Short)) {
                return aNum.longValue() == bNum.longValue();
            }
            return aNum.doubleValue() == bNum.doubleValue();
        }
        return Objects.deepEquals(a, b);
    }
}
