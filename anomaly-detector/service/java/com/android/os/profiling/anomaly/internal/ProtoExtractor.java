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

import android.util.SparseArray;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A lightweight, stub-less proto parser designed to extract structured data from telemetry source
 * buffers (specifically StatsD) without requiring full proto stubs.
 *
 * <p>Because raw proto wire format does not distinguish between strings, bytes, and sub-messages
 * (all use length-delimited wire type), this class must be configured beforehand (via {@link
 * #addMessage}) with the schema of sub-messages we intend to parse recursively. Unconfigured
 * length-delimited fields are returned as raw bytes.
 *
 * <p><b>Limitations & Assumptions:</b>
 *
 * <ul>
 *   <li>This is not a general-purpose proto parser.
 *   <li>It assumes StatsD conventions: `FIXED32` is mapped to float, and integers are varints.
 *   <li>It does not handle zigzag encoding, deprecated `group` tags, or packed repeated fields.
 * </ul>
 *
 * <p>Note: These limitations are specific to StatsD's serialization format and will be addressed
 * when we implement traced parsing.
 */
final class ProtoExtractor {

    private final Map<String, MessageDesc> mMessageDesc = new HashMap<>();

    private static final class MessageDesc {
        // Tags representing messages - will be parsed using their descriptor.
        // This is a class because we may add tag-related metadata in the future, e.g. tag names for
        // debugging. The code is in a different branch and mainly helps development, may not
        // need to be added.
        Map<Integer, String> mMessages = new HashMap<>();
    }

    /** Programmatically defines which tags inside a message are sub-messages. */
    void addMessage(String name, Map<Integer, String> subMessages) {
        MessageDesc desc = mMessageDesc.computeIfAbsent(name, k -> new MessageDesc());
        for (Map.Entry<Integer, String> entry : subMessages.entrySet()) {
            desc.mMessages.put(entry.getKey(), entry.getValue());
        }
    }

    /**
     * Entry point for processing a packet directly from CodedInputStream using pushLimit/popLimit.
     */
    SparseArray<Object> processEntry(int tag, CodedInputStream cis) throws IOException {
        SparseArray<Object> values = new SparseArray<>();
        SparseArray<Object> parsedData = parseData("Atom" + tag, cis);
        values.put(tag, parsedData);
        return values;
    }

    private SparseArray<Object> parseData(String msg, CodedInputStream cis) throws IOException {
        MessageDesc rootDesc = mMessageDesc.get(msg);
        return parseDataMessage(cis, rootDesc);
    }

    private SparseArray<Object> parseDataMessage(CodedInputStream cis, MessageDesc desc)
            throws IOException {
        SparseArray<Object> values = new SparseArray<>();

        while (!cis.isAtEnd()) {
            int tag = cis.readTag();
            if (tag == 0) {
                break;
            }

            int fieldNumber = WireFormat.getTagFieldNumber(tag);
            int wireType = WireFormat.getTagWireType(tag);

            boolean isMessage = desc != null && desc.mMessages.containsKey(fieldNumber);

            Object value = null;
            if (wireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                int length = cis.readRawVarint32();
                if (isMessage) {
                    String targetName = desc.mMessages.get(fieldNumber);
                    MessageDesc targetDesc =
                            targetName != null ? mMessageDesc.get(targetName) : null;
                    int oldLimit = cis.pushLimit(length);
                    value = parseDataMessage(cis, targetDesc);
                    cis.popLimit(oldLimit);
                } else {
                    value = cis.readRawBytes(length);
                }
            } else {
                switch (wireType) {
                    case WireFormat.WIRETYPE_VARINT -> value = cis.readInt64();
                    // Statsd is only using FIXED32 for floats - see stats_log_util.cpp
                    case WireFormat.WIRETYPE_FIXED32 -> value = cis.readFloat();
                    case WireFormat.WIRETYPE_FIXED64 -> value = cis.readDouble();
                    default -> {
                        cis.skipField(tag);
                        continue;
                    }
                }
            }

            if (value != null) {
                Object existing = values.get(fieldNumber);
                if (existing != null) {
                    if (existing instanceof List) {
                        @SuppressWarnings("unchecked")
                        List<Object> listObj = (List<Object>) existing;
                        listObj.add(value);
                    } else {
                        List<Object> listObj = new ArrayList<>();
                        listObj.add(existing);
                        listObj.add(value);
                        values.put(fieldNumber, listObj);
                    }
                } else {
                    values.put(fieldNumber, value);
                }
            }
        }
        return values;
    }
}
