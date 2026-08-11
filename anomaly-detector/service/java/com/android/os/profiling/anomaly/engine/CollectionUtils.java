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
