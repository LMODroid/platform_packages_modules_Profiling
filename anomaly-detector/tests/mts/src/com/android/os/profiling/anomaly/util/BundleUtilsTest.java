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

import static com.google.common.truth.Truth.assertThat;

import android.os.PersistableBundle;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BundleUtilsTest {

    @Test
    public void getAsLong_withNullBundle_returnsDefault() {
        assertThat(BundleUtils.getAsLong(null, "key", 0L)).isEqualTo(0L);
        assertThat(BundleUtils.getAsLong(null, "key", 100L)).isEqualTo(100L);
    }

    @Test
    public void getAsLong_withValidLong_returnsLong() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putLong("key", 100L);
        assertThat(BundleUtils.getAsLong(bundle, "key", 0L)).isEqualTo(100L);
    }

    @Test
    public void getAsLong_withValidInteger_returnsLong() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt("key", 42);
        assertThat(BundleUtils.getAsLong(bundle, "key", 0L)).isEqualTo(42L);
    }

    @Test
    public void getAsLong_withValidDouble_returnsLongTruncated() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putDouble("key", 42.9);
        assertThat(BundleUtils.getAsLong(bundle, "key", 0L)).isEqualTo(42L);
    }

    @Test
    public void getAsLong_withValidString_returnsLong() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "12345");
        assertThat(BundleUtils.getAsLong(bundle, "key", 0L)).isEqualTo(12345L);
    }

    @Test
    public void getAsLong_withValidStringDouble_returnsLongTruncated() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "42.9");
        assertThat(BundleUtils.getAsLong(bundle, "key", 0L)).isEqualTo(42L);
    }

    @Test
    public void getAsLong_withMissingKey_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        assertThat(BundleUtils.getAsLong(bundle, "key", 77L)).isEqualTo(77L);
    }

    @Test
    public void getAsDouble_withNullBundle_returnsDefault() {
        assertThat(BundleUtils.getAsDouble(null, "key", 0.0)).isEqualTo(0.0);
    }

    @Test
    public void getAsDouble_withValidDouble_returnsDouble() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putDouble("key", 99.9);
        assertThat(BundleUtils.getAsDouble(bundle, "key", 0.0)).isEqualTo(99.9);
    }

    @Test
    public void getAsDouble_withValidInteger_returnsDouble() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt("key", 42);
        assertThat(BundleUtils.getAsDouble(bundle, "key", 0.0)).isEqualTo(42.0);
    }

    @Test
    public void getAsDouble_withValidString_returnsDouble() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "99.9");
        assertThat(BundleUtils.getAsDouble(bundle, "key", 0.0)).isEqualTo(99.9);
    }

    @Test
    public void getAsInt_withNullBundle_returnsDefault() {
        assertThat(BundleUtils.getAsInt(null, "key", 0)).isEqualTo(0);
        assertThat(BundleUtils.getAsInt(null, "key", 100)).isEqualTo(100);
    }

    @Test
    public void getAsInt_withValidInt_returnsInt() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putInt("key", 42);
        assertThat(BundleUtils.getAsInt(bundle, "key", 0)).isEqualTo(42);
    }

    @Test
    public void getAsInt_withValidDouble_returnsIntTruncated() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putDouble("key", 42.9);
        assertThat(BundleUtils.getAsInt(bundle, "key", 0)).isEqualTo(42);
    }

    @Test
    public void getAsInt_withValidString_returnsInt() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "12345");
        assertThat(BundleUtils.getAsInt(bundle, "key", 0)).isEqualTo(12345);
    }

    @Test
    public void getAsInt_withValidStringDouble_returnsIntTruncated() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "42.9");
        assertThat(BundleUtils.getAsInt(bundle, "key", 0)).isEqualTo(42);
    }

    @Test
    public void getAsInt_withMissingKey_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        assertThat(BundleUtils.getAsInt(bundle, "key", 77)).isEqualTo(77);
    }

    @Test
    public void getAsLong_withMalformedString_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "invalid_number");
        assertThat(BundleUtils.getAsLong(bundle, "key", 77L)).isEqualTo(77L);
    }

    @Test
    public void getAsInt_withMalformedString_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "invalid_number");
        assertThat(BundleUtils.getAsInt(bundle, "key", 77)).isEqualTo(77);
    }

    @Test
    public void getAsLong_withNaNString_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "NaN");
        assertThat(BundleUtils.getAsLong(bundle, "key", 77L)).isEqualTo(77L);
        bundle.putString("key", "Infinity");
        assertThat(BundleUtils.getAsLong(bundle, "key", 77L)).isEqualTo(77L);
        bundle.putString("key", "-Infinity");
        assertThat(BundleUtils.getAsLong(bundle, "key", 77L)).isEqualTo(77L);
    }

    @Test
    public void getAsInt_withNaNString_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "NaN");
        assertThat(BundleUtils.getAsInt(bundle, "key", 77)).isEqualTo(77);
        bundle.putString("key", "Infinity");
        assertThat(BundleUtils.getAsInt(bundle, "key", 77)).isEqualTo(77);
        bundle.putString("key", "-Infinity");
        assertThat(BundleUtils.getAsInt(bundle, "key", 77)).isEqualTo(77);
    }

    @Test
    public void getAsDouble_withNaNString_returnsDefault() {
        PersistableBundle bundle = new PersistableBundle();
        bundle.putString("key", "NaN");
        assertThat(BundleUtils.getAsDouble(bundle, "key", 77.0)).isEqualTo(77.0);
        bundle.putString("key", "Infinity");
        assertThat(BundleUtils.getAsDouble(bundle, "key", 77.0)).isEqualTo(77.0);
        bundle.putString("key", "-Infinity");
        assertThat(BundleUtils.getAsDouble(bundle, "key", 77.0)).isEqualTo(77.0);
    }
}
