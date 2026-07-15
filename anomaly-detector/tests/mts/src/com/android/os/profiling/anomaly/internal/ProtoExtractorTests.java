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

package com.android.os.profiling.anomaly.internal;

import static com.google.common.truth.Truth.assertThat;

import android.util.SparseArray;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.protobuf.ByteString;
import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.WireFormat;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RunWith(AndroidJUnit4.class)
public final class ProtoExtractorTests {

    private static final int TEST_ATOM_ID = 100;
    private static final String ROOT_MSG_NAME = "Atom100";
    private static final String SUB_MSG_NAME = "SubMsg";

    private ProtoExtractor mExtractor;

    @Before
    public void setUp() {
        mExtractor = new ProtoExtractor();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void parseRawPrimitives() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeInt64(1, 42L);
        cos.writeFloat(2, 100.5f);
        cos.writeDouble(3, 200.5);
        cos.flush();

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);

        assertThat(entry.indexOfKey(TEST_ATOM_ID)).isAtLeast(0);
        SparseArray<Object> testAtom = (SparseArray<Object>) entry.get(TEST_ATOM_ID);
        assertThat(testAtom.get(1)).isEqualTo(42L);
        assertThat(testAtom.get(2)).isEqualTo(100.5f);
        assertThat(testAtom.get(3)).isEqualTo(200.5);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void addMessage_subMessage() throws Exception {
        ByteArrayOutputStream subBaos = new ByteArrayOutputStream();
        CodedOutputStream subCos = CodedOutputStream.newInstance(subBaos);
        subCos.writeInt64(1, 10L);
        subCos.flush();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeBytes(1, ByteString.copyFrom(subBaos.toByteArray()));
        cos.flush();

        Map<Integer, String> subMessages = new HashMap<>();
        subMessages.put(1, SUB_MSG_NAME);
        mExtractor.addMessage(ROOT_MSG_NAME, subMessages);

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);
        SparseArray<Object> root = (SparseArray<Object>) entry.get(TEST_ATOM_ID);

        assertThat(root.indexOfKey(1)).isAtLeast(0);
        SparseArray<Object> sub = (SparseArray<Object>) root.get(1);
        assertThat(sub.get(1)).isEqualTo(10L);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void addMessage_repeatedMessageList() throws Exception {
        ByteArrayOutputStream subBaos1 = new ByteArrayOutputStream();
        CodedOutputStream subCos1 = CodedOutputStream.newInstance(subBaos1);
        subCos1.writeInt64(1, 10L);
        subCos1.flush();

        ByteArrayOutputStream subBaos2 = new ByteArrayOutputStream();
        CodedOutputStream subCos2 = CodedOutputStream.newInstance(subBaos2);
        subCos2.writeInt64(1, 20L);
        subCos2.flush();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeBytes(1, ByteString.copyFrom(subBaos1.toByteArray()));
        cos.writeBytes(1, ByteString.copyFrom(subBaos2.toByteArray()));
        cos.flush();

        Map<Integer, String> subMessages = new HashMap<>();
        subMessages.put(1, SUB_MSG_NAME);
        mExtractor.addMessage(ROOT_MSG_NAME, subMessages);

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);
        SparseArray<Object> root = (SparseArray<Object>) entry.get(TEST_ATOM_ID);

        assertThat(root.indexOfKey(1)).isAtLeast(0);
        List<Object> list = (List<Object>) root.get(1);
        assertThat(list).hasSize(2);

        SparseArray<Object> sub1 = (SparseArray<Object>) list.get(0);
        assertThat(sub1.get(1)).isEqualTo(10L);

        SparseArray<Object> sub2 = (SparseArray<Object>) list.get(1);
        assertThat(sub2.get(1)).isEqualTo(20L);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void parse_bytesField() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeBytes(1, ByteString.copyFromUtf8("hello"));
        cos.flush();

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);

        SparseArray<Object> testAtom = (SparseArray<Object>) entry.get(TEST_ATOM_ID);
        assertThat(testAtom.indexOfKey(1)).isAtLeast(0);
        byte[] bytes = (byte[]) testAtom.get(1);
        assertThat(new String(bytes)).isEqualTo("hello");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void parse_repeatedScalars() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeInt64(1, 42L);
        cos.writeInt64(1, 43L);
        cos.flush();

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);

        SparseArray<Object> testAtom = (SparseArray<Object>) entry.get(TEST_ATOM_ID);
        assertThat(testAtom.indexOfKey(1)).isAtLeast(0);
        List<?> list = (List<?>) testAtom.get(1);
        assertThat(list).containsExactly(42L, 43L).inOrder();
    }

    @Test(expected = IOException.class)
    public void parse_malformedData_throwsIOException() throws Exception {
        // Tag 1 (varint), value 1, Tag 2 (length delimited) but no length/data
        byte[] malformed = new byte[] {0x08, 0x01, 0x12};
        CodedInputStream cis = CodedInputStream.newInstance(malformed);
        mExtractor.processEntry(TEST_ATOM_ID, cis);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void parse_unsupportedWireType_skipped() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        int tag = (1 << 3) | WireFormat.WIRETYPE_START_GROUP;
        cos.writeRawVarint32(tag);
        cos.writeInt64(3, 99L);
        int endTag = (1 << 3) | WireFormat.WIRETYPE_END_GROUP;
        cos.writeRawVarint32(endTag);
        cos.writeInt64(2, 42L);
        cos.flush();

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);
        SparseArray<Object> testAtom = (SparseArray<Object>) entry.get(TEST_ATOM_ID);

        assertThat(testAtom.indexOfKey(1)).isLessThan(0);
        assertThat(testAtom.indexOfKey(3)).isLessThan(0);
        assertThat(testAtom.get(2)).isEqualTo(42L);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void parse_missingSchemaSubMessage_parsedAsBytes() throws Exception {
        ByteArrayOutputStream subBaos = new ByteArrayOutputStream();
        CodedOutputStream subCos = CodedOutputStream.newInstance(subBaos);
        subCos.writeInt64(1, 10L);
        subCos.flush();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        cos.writeBytes(1, ByteString.copyFrom(subBaos.toByteArray()));
        cos.flush();

        CodedInputStream cis = CodedInputStream.newInstance(baos.toByteArray());
        SparseArray<Object> entry = mExtractor.processEntry(TEST_ATOM_ID, cis);
        SparseArray<Object> root = (SparseArray<Object>) entry.get(TEST_ATOM_ID);

        assertThat(root.indexOfKey(1)).isAtLeast(0);
        Object value = root.get(1);
        assertThat(value).isInstanceOf(byte[].class);
        assertThat((byte[]) value).isEqualTo(subBaos.toByteArray());
    }
}
