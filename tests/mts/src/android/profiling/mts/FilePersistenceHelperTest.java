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

package android.profiling.mts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import android.os.QueuedResultsWrapper;
import android.os.profiling.protobuf.MessageLite;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.profiling.utils.FilePersistenceHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class FilePersistenceHelperTest {

    private File mTestFile;

    @Before
    public void setUp() throws Exception {
        File cacheDir = InstrumentationRegistry.getInstrumentation().getContext().getCacheDir();
        mTestFile = new File(cacheDir, "test_persist.pb");
        if (mTestFile.exists()) {
            mTestFile.delete();
        }
    }

    @After
    public void tearDown() throws Exception {
        if (mTestFile != null && mTestFile.exists()) {
            mTestFile.delete();
        }
    }

    @Test
    public void testWriteAndRead_Success() {
        QueuedResultsWrapper expected = QueuedResultsWrapper.newBuilder().build();

        assertTrue(FilePersistenceHelper.writeProto(mTestFile, expected));
        assertTrue(mTestFile.exists());

        QueuedResultsWrapper actual =
                FilePersistenceHelper.readProto(mTestFile, QueuedResultsWrapper.parser());
        assertNotNull(actual);
        assertEquals(expected, actual);
    }

    @Test
    public void testWrite_NullParams() {
        assertFalse(
                FilePersistenceHelper.writeProto(null, QueuedResultsWrapper.getDefaultInstance()));
        assertFalse(FilePersistenceHelper.writeProto(mTestFile, null));
    }

    @Test
    public void testRead_NullParams() {
        assertNull(FilePersistenceHelper.readProto(null, QueuedResultsWrapper.parser()));
        assertNull(FilePersistenceHelper.readProto(mTestFile, null));
    }

    @Test
    public void testRead_FileNotFound() {
        assertNull(FilePersistenceHelper.readProto(mTestFile, QueuedResultsWrapper.parser()));
    }

    @Test
    public void testWrite_ExceptionPath() throws Exception {
        MessageLite mockMessage = mock(MessageLite.class);
        doThrow(new IOException("Test Exception"))
                .when(mockMessage)
                .writeTo(any(java.io.OutputStream.class));

        assertFalse(FilePersistenceHelper.writeProto(mTestFile, mockMessage));
        assertFalse(mTestFile.exists());
    }

    @Test
    public void testWrite_InvalidPathException() {
        File dirFile = InstrumentationRegistry.getInstrumentation().getContext().getCacheDir();
        dirFile.mkdirs();
        assertFalse(
                FilePersistenceHelper.writeProto(
                        dirFile, QueuedResultsWrapper.getDefaultInstance()));
    }

    @Test
    public void testDelete_Success() throws Exception {
        assertTrue(mTestFile.createNewFile());
        assertTrue(mTestFile.exists());

        FilePersistenceHelper.delete(mTestFile);
        assertFalse(mTestFile.exists());
    }

    @Test
    public void testDelete_NullOrNonExistent() {
        FilePersistenceHelper.delete(null);
        FilePersistenceHelper.delete(mTestFile);
    }
}
