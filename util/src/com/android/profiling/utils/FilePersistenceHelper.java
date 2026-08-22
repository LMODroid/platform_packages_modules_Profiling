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

package com.android.profiling.utils;

import android.util.AtomicFile;
import android.util.Log;

import com.google.protobuf.MessageLite;
import com.google.protobuf.Parser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/** Helper class for atomic file persistence operations using Protobuf. */
public class FilePersistenceHelper {
    private static final String TAG = FilePersistenceHelper.class.getSimpleName();

    /**
     * Writes a proto message to a file atomically.
     *
     * @param file The file to write to.
     * @param message The proto message to write.
     * @return {@code true} if the write was successful, {@code false} otherwise.
     */
    public static boolean writeProto(File file, MessageLite message) {
        if (file == null || message == null || file.isDirectory()) {
            return false;
        }
        AtomicFile atomicFile = new AtomicFile(file);
        FileOutputStream out = null;
        try {
            out = atomicFile.startWrite();
            message.writeTo(out);
            atomicFile.finishWrite(out);
            return true;
        } catch (Exception e) {
            if (out != null) {
                atomicFile.failWrite(out);
            }
            Log.e(TAG, "Failed to write proto to " + file, e);
            return false;
        }
    }

    /**
     * Reads a proto message from a file atomically.
     *
     * @param file The file to read from.
     * @param parser The proto parser.
     * @param <T> The proto message type.
     * @return The parsed proto message, or {@code null} if read/parse failed or file not found.
     */
    public static <T extends MessageLite> T readProto(File file, Parser<T> parser) {
        if (file == null || parser == null || file.isDirectory()) {
            return null;
        }
        AtomicFile atomicFile = new AtomicFile(file);
        try (FileInputStream in = atomicFile.openRead()) {
            return parser.parseFrom(in);
        } catch (java.io.FileNotFoundException e) {
            // Expected if file has not been persisted yet.
            return null;
        } catch (Exception e) {
            Log.e(TAG, "Failed to read proto from " + file, e);
            return null;
        }
    }

    /**
     * Deletes a file safely.
     *
     * @param file The file to delete.
     */
    public static void delete(File file) {
        if (file == null || file.isDirectory()) {
            return;
        }
        try {
            if (file.exists()) {
                file.delete();
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Failed to delete file: " + file, e);
        }
    }
}
