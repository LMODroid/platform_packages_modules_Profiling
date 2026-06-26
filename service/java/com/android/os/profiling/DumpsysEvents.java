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

package android.os.profiling;

/** Container class for the event structs logged for dumpsys reporting. */
public final class DumpsysEvents {

    private DumpsysEvents() {}

    public static final class TriggerEvent {
        public final int uid;
        public final String packageName;
        public final int triggerType;
        public final String decision;
        public final String details;

        public TriggerEvent(
                int uid, String packageName, int triggerType, String decision, String details) {
            this.uid = uid;
            this.packageName = packageName;
            this.triggerType = triggerType;
            this.decision = decision;
            this.details = details;
        }
    }

    public static final class DeliveryEvent {
        public final int uid;
        public final String packageName;
        public final String fileType;
        public final long fileSize;
        public final String status;
        public final String details;

        public DeliveryEvent(
                int uid,
                String packageName,
                String fileType,
                long fileSize,
                String status,
                String details) {
            this.uid = uid;
            this.packageName = packageName;
            this.fileType = fileType;
            this.fileSize = fileSize;
            this.status = status;
            this.details = details;
        }
    }

    public static final class BackgroundTraceEvent {
        public final String sessionName;
        public final String eventType;
        public final String details;

        public BackgroundTraceEvent(String sessionName, String eventType, String details) {
            this.sessionName = sessionName;
            this.eventType = eventType;
            this.details = details;
        }
    }

    public static final class RequestEvent {
        public final int uid;
        public final String packageName;
        public final int profilingType;
        public final String status;
        public final String details;

        public RequestEvent(
                int uid, String packageName, int profilingType, String status, String details) {
            this.uid = uid;
            this.packageName = packageName;
            this.profilingType = profilingType;
            this.status = status;
            this.details = details;
        }
    }
}
