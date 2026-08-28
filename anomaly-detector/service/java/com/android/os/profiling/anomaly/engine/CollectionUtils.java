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
import android.text.TextUtils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.Objects;

/** Utility methods for working with collections inside the AST. */
@Hide
final class CollectionUtils {

    private CollectionUtils() {
        // Prevent instantiation
    }

    /**
     * Casts or converts various collection types (including primitive arrays) to an Iterable for
     * uniform lazy evaluation in the AST.
     *
     * @param collection The raw object from a SignalCollector or AST evaluation.
     * @return An Iterable, or null if the collection is null or an unrecognized scalar.
     */
    @Nullable
    public static Iterable<?> toIterable(@Nullable Object collection) {
        if (collection == null) return null;
        if (collection instanceof Iterable<?>) return (Iterable<?>) collection;

        if (collection instanceof Object[] arr) {
            return Arrays.asList(arr);
        }

        if (collection instanceof int[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof long[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof double[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof float[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof boolean[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof byte[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof short[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }
        if (collection instanceof char[] arr) {
            return () ->
                    new Iterator<Object>() {
                        int mI = 0;

                        @Override
                        public boolean hasNext() {
                            return mI < arr.length;
                        }

                        @Override
                        public Object next() {
                            return arr[mI++];
                        }
                    };
        }

        return null;
    }

    /**
     * Determines the size of a collection or array safely.
     *
     * @return The size of the collection, or -1 if not a recognized collection type.
     */
    public static int sizeOf(@Nullable Object collection) {
        if (collection == null) return -1;
        if (collection instanceof Collection<?> c) return c.size();
        if (collection instanceof Object[] arr) return arr.length;
        if (collection instanceof int[] arr) return arr.length;
        if (collection instanceof long[] arr) return arr.length;
        if (collection instanceof double[] arr) return arr.length;
        if (collection instanceof float[] arr) return arr.length;
        if (collection instanceof boolean[] arr) return arr.length;
        if (collection instanceof byte[] arr) return arr.length;
        if (collection instanceof short[] arr) return arr.length;
        if (collection instanceof char[] arr) return arr.length;
        if (collection instanceof Iterable<?> iter) {
            int count = 0;
            for (Object ignored : iter) {
                count++;
            }
            return count;
        }
        return -1;
    }

    /**
     * Safely compares two objects across supported data types (numbers, strings, byte arrays, and
     * booleans).
     *
     * <pre>
     * Operand A  | Operand B  | Coercion / Comparison Rule
     * -----------+------------+--------------------------------------------------
     * Boolean    | Boolean    | Canonical match: true, 1.0, 1, "true", byte[]("true")
     * Integral   | Integral   | Preserves 64-bit precision (longValue() equality)
     * Number     | Float/Dbl  | Floating-point equality (doubleValue() == doubleValue())
     * byte[]     | Text       | Decodes byte[] as UTF-8, checks contentEquals()
     * Text       | Text       | Compares character sequences via TextUtils.equals()
     * byte[]     | byte[]     | Compares exact byte arrays via Arrays.equals()
     * Any        | null       | true only if both operands are null
     * Other      | Other      | Fallback to Objects.deepEquals()
     * </pre>
     */
    public static boolean safeEquals(@Nullable Object a, @Nullable Object b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }

        // 1. Canonicalize boolean states (booleans, 1.0/0.0 flags, "true"/"false" text, byte[])
        Object oA = normalizeBoolean(a);
        Object oB = normalizeBoolean(b);

        // 2. Numeric comparisons: preserving 64-bit precision for integrals, double for floats
        if (oA instanceof Number aNum && oB instanceof Number bNum) {
            if ((oA instanceof Integer
                            || oA instanceof Long
                            || oA instanceof Byte
                            || oA instanceof Short)
                    && (oB instanceof Integer
                            || oB instanceof Long
                            || oB instanceof Byte
                            || oB instanceof Short)) {
                return aNum.longValue() == bNum.longValue();
            }
            return aNum.doubleValue() == bNum.doubleValue();
        }

        // 3. String & byte[] comparisons
        if (oA instanceof byte[] aBytes && oB instanceof byte[] bBytes) {
            return Arrays.equals(aBytes, bBytes);
        }
        if (oA instanceof byte[] aBytes && oB instanceof CharSequence bSeq) {
            return new String(aBytes, StandardCharsets.UTF_8).contentEquals(bSeq);
        }
        if (oA instanceof CharSequence aSeq && oB instanceof byte[] bBytes) {
            return new String(bBytes, StandardCharsets.UTF_8).contentEquals(aSeq);
        }
        if (oA instanceof CharSequence aSeq && oB instanceof CharSequence bSeq) {
            return TextUtils.equals(aSeq, bSeq);
        }

        return Objects.deepEquals(oA, oB);
    }

    @Nullable
    private static Object normalizeBoolean(@Nullable Object obj) {
        if (obj instanceof Number num) {
            double d = num.doubleValue();
            if (d == 1.0) return Boolean.TRUE;
            if (d == 0.0) return Boolean.FALSE;
        }
        String s =
                (obj instanceof byte[] b)
                        ? new String(b, StandardCharsets.UTF_8)
                        : (obj instanceof CharSequence cs ? cs.toString() : null);
        if ("true".equalsIgnoreCase(s)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(s)) return Boolean.FALSE;
        return obj;
    }
}
