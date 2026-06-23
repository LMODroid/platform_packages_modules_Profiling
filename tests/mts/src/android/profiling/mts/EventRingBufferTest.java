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

import static com.google.common.truth.Truth.assertThat;

import androidx.test.runner.AndroidJUnit4;

import com.android.profiling.utils.EventRingBuffer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public final class EventRingBufferTest {

    @Test
    public void testCapacityEviction() {
        // Capacity = 3, max age = 24 hours (86400000 ms)
        EventRingBuffer<String> buffer = new EventRingBuffer<>(3, 86400000L);

        buffer.add("A");
        buffer.add("B");
        buffer.add("C");

        List<EventRingBuffer.Entry<String>> events = buffer.getEvents();
        assertThat(events).hasSize(3);
        assertThat(events.get(0).event).isEqualTo("A");
        assertThat(events.get(1).event).isEqualTo("B");
        assertThat(events.get(2).event).isEqualTo("C");

        // Add 4th item, "A" should be evicted
        buffer.add("D");

        events = buffer.getEvents();
        assertThat(events).hasSize(3);
        assertThat(events.get(0).event).isEqualTo("B");
        assertThat(events.get(1).event).isEqualTo("C");
        assertThat(events.get(2).event).isEqualTo("D");
    }

    @Test
    public void testAgeEviction() {
        // Capacity = 10, max age = 100 milliseconds
        long[] mockTime = {1000L};
        EventRingBuffer<String> buffer = new EventRingBuffer<>(10, 100L, () -> mockTime[0]);

        buffer.add("A");
        buffer.add("B");

        List<EventRingBuffer.Entry<String>> events = buffer.getEvents();
        assertThat(events).hasSize(2);

        // Advance time to let them expire
        mockTime[0] += 150;

        // Retrieving events should evict the expired ones
        events = buffer.getEvents();
        assertThat(events).isEmpty();
    }

    @Test
    public void testSetMaxAgeMsEvictsExpired() {
        long[] mockTime = {1000L};
        EventRingBuffer<String> buffer = new EventRingBuffer<>(10, 500L, () -> mockTime[0]);

        buffer.add("A"); // added at 1000ms

        // Advance time to 1150ms (150ms has passed)
        mockTime[0] = 1150L;

        // With original 500ms max age, "A" is still valid
        assertThat(buffer.getEvents()).hasSize(1);

        // Update max age to 100ms (so cutoff is 1150 - 100 = 1050ms)
        // Since "A" was added at 1000ms, it is now expired (1000 < 1050)
        buffer.setMaxAgeMs(100L);

        // This should trigger eviction
        assertThat(buffer.getEvents()).isEmpty();
    }

    @Test
    public void testSetCapacityShrinksBuffer() {
        EventRingBuffer<String> buffer = new EventRingBuffer<>(5, 86400000L);

        buffer.add("A");
        buffer.add("B");
        buffer.add("C");
        buffer.add("D");
        buffer.add("E");

        List<EventRingBuffer.Entry<String>> events = buffer.getEvents();
        assertThat(events).hasSize(5);

        // Reduce capacity to 3
        buffer.setCapacity(3);

        // Should keep only the 3 most recent: "C", "D", "E"
        events = buffer.getEvents();
        assertThat(events).hasSize(3);
        assertThat(events.get(0).event).isEqualTo("C");
        assertThat(events.get(1).event).isEqualTo("D");
        assertThat(events.get(2).event).isEqualTo("E");
    }

    @Test
    public void testSetCapacityGrowsBuffer() {
        EventRingBuffer<String> buffer = new EventRingBuffer<>(2, 86400000L);

        buffer.add("A");
        buffer.add("B");

        // Grow capacity to 4
        buffer.setCapacity(4);

        buffer.add("C");
        buffer.add("D");

        // All 4 should be retained since capacity is now 4
        List<EventRingBuffer.Entry<String>> events = buffer.getEvents();
        assertThat(events).hasSize(4);
        assertThat(events.get(0).event).isEqualTo("A");
        assertThat(events.get(1).event).isEqualTo("B");
        assertThat(events.get(2).event).isEqualTo("C");
        assertThat(events.get(3).event).isEqualTo("D");
    }

    @Test
    public void testConcurrentAccess() throws InterruptedException {
        final EventRingBuffer<Integer> buffer = new EventRingBuffer<>(1000, 86400000L);
        int numThreads = 5;
        int additionsPerThread = 200;
        Thread[] threads = new Thread[numThreads];

        for (int i = 0; i < numThreads; i++) {
            final int threadId = i;
            threads[i] =
                    new Thread(
                            () -> {
                                for (int j = 0; j < additionsPerThread; j++) {
                                    buffer.add(threadId * 1000 + j);
                                    // Occasionally read
                                    if (j % 50 == 0) {
                                        buffer.getEvents();
                                    }
                                }
                            });
            threads[i].start();
        }

        for (Thread thread : threads) {
            thread.join();
        }

        List<EventRingBuffer.Entry<Integer>> events = buffer.getEvents();
        assertThat(events).hasSize(numThreads * additionsPerThread);
    }
}
