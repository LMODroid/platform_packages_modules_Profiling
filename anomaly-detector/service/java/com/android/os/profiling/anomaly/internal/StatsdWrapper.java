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

import android.annotation.Hide;
import android.annotation.Nullable;
import android.os.profiling.anomaly.beta.flags.Flags;
import android.util.SparseArray;

import com.android.internal.annotations.Keep;
import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.util.LogUtil;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.WireFormat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Static statsd wrapper used by all detectors that need atoms. */
@Hide
public final class StatsdWrapper {
    // This tag is used for the entire anomaly detection feature, not just this class.
    private static final String TAG = "AnomalyDetectorStatsd";
    private static final LogUtil sLog = new LogUtil(TAG);
    private static volatile String sJniLibraryName = "anomaly_detector_service_jni";

    static final int FIELD_SIMPLE_ATOM_MATCHER_ATOM_ID = 1;

    static final long DEFAULT_PULL_FREQUENCY_MILLIS = 60000L;

    static final int FIELD_SHELL_SUBSCRIPTION_PUSHED = 1;
    static final int FIELD_SHELL_SUBSCRIPTION_PULLED = 2;

    // Field number for 'atom' in ShellData proto.
    // Defined in packages/modules/StatsD/statsd/src/shell/shell_data.proto
    // Protos are guaranteed to not change in incompatible ways.
    private static final int FIELD_SHELL_DATA_ATOM = 1;

    private static final Object sLock = new Object();
    static volatile boolean sLoaded = false;
    private static volatile boolean sSkipNativeForTesting = false;
    private static final AtomicInteger sTestSubIdGenerator = new AtomicInteger(1);

    // The active subscription - including the subscriptionId that acts as a version. Callbacks
    // will be ignored if the active version of the subscription has changed. Can be null if
    // subscription is disabled or failed.
    @Nullable private static volatile SubscriptionInfo sActiveSubscription;

    private static boolean sSetupDone = false;

    // Prevent instantiation
    private StatsdWrapper() {}

    /** Testing only - bypass native init for host tests. */
    @VisibleForTesting
    public static void setSkipNativeForTesting(boolean skip) {
        synchronized (sLock) {
            sSkipNativeForTesting = skip;
        }
    }

    /**
     * Subscription info for statsd subscriptions. Updated on rules change or for testing. This is
     * constructed with the desired schema and callbacks, and holds statistics useful for tests and
     * debugging, internal use only. It is public only to allow the shell to use it, also for
     * debugging/testing.
     */
    public static final class SubscriptionInfo {
        // Exposed fields are intentional and used internally as a struct-like object.
        // They are public only for testing and shell command access.

        public final ProtoExtractor protoExtractor;

        /** Callbacks for push atoms. Pull atoms are not supported. */
        public final Map<Integer, Set<StatsdCallback>> callbacks;

        private volatile int mSubscriptionId;

        public int getSubscriptionId() {
            return mSubscriptionId;
        }

        // While these fields are primarily used for tests, they are accessed from shell commands
        // used in integration tests and debugging and thus cannot be annotated with
        // @VisibleForTesting.
        public final AtomicInteger dataPackets = new AtomicInteger();
        public final AtomicInteger dataPacketsLen = new AtomicInteger();
        public final AtomicInteger callbackCounter = new AtomicInteger();

        public SubscriptionInfo(
                @Nullable Map<String, Map<Integer, String>> schemas,
                Map<Integer, Set<StatsdCallback>> callbacks) {
            this.protoExtractor = new ProtoExtractor();
            if (schemas != null) {
                for (Map.Entry<String, Map<Integer, String>> entry : schemas.entrySet()) {
                    this.protoExtractor.addMessage(entry.getKey(), entry.getValue());
                }
            }
            this.callbacks = callbacks;
        }

        public SubscriptionInfo(Map<Integer, Set<StatsdCallback>> callbacks) {
            this(null, callbacks);
        }
    }

    /**
     * Callback interface for receiving parsed atom entries. The implementation is expected to not
     * block or do expensive operations, it may be called in a binder context or from a thread
     * reading atoms from a stream - any blocking operation should be dispatched.
     */
    public interface StatsdCallback {
        // Note: StatsDimensionValue (android.os) is a parcel used by StatsD anomaly detection,
        // passed in a broadcast. Our dynamic collector interface will be a Bundle with
        // different semantics. The onAtom interface is internal and low level and may change
        // or be adapted to a different interface - there is no guarantee of stability for internal
        // implementation details, this is not a system API.

        /**
         * Called when an atom subscription receives data. The keys are the field IDs, which in case
         * of statsd atoms are small numbers. The values are Long/Float/Double/byte[] or a
         * SparseArray of the types above.
         *
         * @param id atom ID.
         * @param entry parsed proto entry.
         */
        void onAtom(int id, SparseArray<Object> entry);
    }

    /**
     * Sets the JNI library name to use for testing.
     *
     * @param name the name of the JNI library.
     */
    @VisibleForTesting
    public static void setJniLibraryNameForTesting(String name) {
        synchronized (sLock) {
            sJniLibraryName = name;
        }
    }

    private static void loadNative() {
        synchronized (sLock) {
            if (sLoaded || sSkipNativeForTesting) {
                return;
            }
            if (!Flags.anomalyDetectorRuleEngine()) {
                sLog.i("Statsd detector flag disabled - skipping native init");
                return;
            }
            try {
                System.loadLibrary(sJniLibraryName);
                sLoaded = true;
                if (!sSetupDone) {
                    nativeSetup();
                    sSetupDone = true;
                }
            } catch (Throwable e) {
                sLog.e("Failed to load JNI library - statsd detector disabled", e);
            }
        }
    }

    /** Loads the JNI library for testing, bypassing the skip flag. */
    @VisibleForTesting
    public static void loadNativeForTesting() {
        synchronized (sLock) {
            boolean originalSkip = sSkipNativeForTesting;
            sSkipNativeForTesting = false;
            loadNative();
            sSkipNativeForTesting = originalSkip;
        }
    }

    /** Resets the static state of the wrapper for testing. */
    @VisibleForTesting
    public static void resetForTesting() {
        synchronized (sLock) {
            sLoaded = false;
            sSetupDone = false;
            sSkipNativeForTesting = false;
            sActiveSubscription = null;
            sSubscriptionListeners.clear();
        }
    }

    /** Returns true if the JNI library is loaded. */
    @VisibleForTesting
    public static boolean isJniLoadedForTesting() {
        synchronized (sLock) {
            loadNative();
            return sLoaded;
        }
    }

    /** Listener interface for tracking subscription updates in tests. */
    @VisibleForTesting
    public interface OnSubscriptionUpdatedListener {
        /**
         * Called when the active statsd subscription is updated or removed.
         *
         * @param activeConfig the new active subscription info, or null if removed
         */
        void onSubscriptionUpdated(@Nullable SubscriptionInfo activeConfig);
    }

    private static final List<OnSubscriptionUpdatedListener> sSubscriptionListeners =
            new CopyOnWriteArrayList<>();

    /**
     * Registers a listener for subscription updates in tests.
     *
     * @param listener the listener to add
     */
    @VisibleForTesting
    public static void addOnSubscriptionUpdatedListener(OnSubscriptionUpdatedListener listener) {
        sSubscriptionListeners.add(listener);
    }

    /**
     * Unregisters a listener for subscription updates in tests.
     *
     * @param listener the listener to remove
     */
    @VisibleForTesting
    public static void removeOnSubscriptionUpdatedListener(OnSubscriptionUpdatedListener listener) {
        sSubscriptionListeners.remove(listener);
    }

    private static void notifySubscriptionUpdated(@Nullable SubscriptionInfo activeConfig) {
        for (OnSubscriptionUpdatedListener listener : sSubscriptionListeners) {
            listener.onSubscriptionUpdated(activeConfig);
        }
    }

    /*
     * Note on subscription updates and race window:
     * Atom delivery is not guaranteed and atoms may be dropped in statsd as well. To keep things
     * deterministic and simple, we accept a small window when the config is updated where we may
     * not receive atoms (`sActiveSubscription` assigned after `nativeAddSubscription` returns).
     * The `token` parameter passed from native is available for future changes and if high-priority
     * atoms are added to statsd where strict delivery guarantees across updates are required.
     */
    /** Callback from JNI. */
    @Keep
    @VisibleForTesting
    public static void onSubscriptionDataStatic(
            int subscriptionId, int reason, byte[] payload, int token) {
        if (!Flags.anomalyDetectorRuleEngine()) {
            return;
        }
        SubscriptionInfo activeSubscription = sActiveSubscription;
        if (activeSubscription != null && activeSubscription.mSubscriptionId == subscriptionId) {
            onSubscriptionData(activeSubscription, reason, payload);
            if (reason == REASON_SUBSCRIPTION_ENDED) {
                sLog.w("Previous subscription ended: subId=" + subscriptionId);
                // The previous active config is no longer referenced - we just note that it ended.
                // Data from previous config will be ignored, new active subscription will get same
                // data.
            }
        }
    }

    /**
     * Called when subscription data is received from stats. This is called from native and tests.
     */
    private static void onSubscriptionData(SubscriptionInfo config, int reason, byte[] payload) {
        config.dataPackets.incrementAndGet();
        if (payload == null || payload.length == 0) {
            return;
        }
        config.dataPacketsLen.addAndGet(payload.length);

        try {
            CodedInputStream cis = CodedInputStream.newInstance(payload);
            while (!cis.isAtEnd()) {
                int tag = cis.readTag();
                int fieldNumber = WireFormat.getTagFieldNumber(tag);
                int wireType = WireFormat.getTagWireType(tag);

                // Statsd sends a repeated list, with tag 1 encoding an atom
                if (fieldNumber == FIELD_SHELL_DATA_ATOM
                        && wireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                    int length = cis.readRawVarint32();
                    int oldLimit = cis.pushLimit(length);

                    while (!cis.isAtEnd()) {
                        int atomTag = cis.readTag();
                        if (atomTag == 0) {
                            break;
                        }
                        int atomFieldNumber = WireFormat.getTagFieldNumber(atomTag);
                        int atomWireType = WireFormat.getTagWireType(atomTag);

                        if (atomWireType == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                            int atomLength = cis.readRawVarint32();
                            int atomOldLimit = cis.pushLimit(atomLength);

                            SparseArray<Object> entry =
                                    config.protoExtractor.processEntry(atomFieldNumber, cis);

                            cis.popLimit(atomOldLimit);

                            Set<StatsdCallback> cbs = config.callbacks.get(atomFieldNumber);
                            if (cbs != null) {
                                for (StatsdCallback cb : cbs) {
                                    config.callbackCounter.incrementAndGet();
                                    try {
                                        cb.onAtom(atomFieldNumber, entry);
                                    } catch (Throwable t) {
                                        sLog.e("Callback failed for atom " + atomFieldNumber, t);
                                    }
                                }
                            }
                        } else {
                            cis.skipField(atomTag);
                        }
                    }
                    cis.popLimit(oldLimit);
                } else {
                    cis.skipField(tag);
                }
            }
        } catch (Throwable e) {
            // the caller is also catching throwable - better safe.
            sLog.e("Failed to process subscription data", e);
        }
    }

    /**
     * Creates a new statsd subscription and cancels the old one if the aggregated atom config
     * changes. In case of an error, the system will be in 'off' state - not collecting any atom,
     * since it may lead to inconsistent rules. Rule updater will get an "IllegalStateException" if
     * this method returns false - and may choose to re-apply the old rules or operate with a subset
     * of the new rules.
     *
     * <p>This is only public to allow shell access for test/troubleshooting and will be used at the
     * end of rule update - not intended for use in detectors/collectors or other code.
     */
    public static boolean updateSubscription(SubscriptionInfo newConfig) {
        synchronized (sLock) {
            loadNative(); // make sure it is loaded - the flag may have been enabled after.

            // Note that we can't unload the library - disabling the flag only stops
            // subscription. If flag is turned off at runtime we will unsubscribe. The callback also
            // stops processing new data.

            if (newConfig == null
                    || newConfig.callbacks.isEmpty()
                    || !Flags.anomalyDetectorRuleEngine()) {
                SubscriptionInfo activeSubscription = sActiveSubscription;
                if (activeSubscription != null && activeSubscription.mSubscriptionId > 0) {
                    if (!sSkipNativeForTesting) {
                        nativeRemoveSubscription(activeSubscription.mSubscriptionId);
                    }
                    sActiveSubscription = null;
                    sLog.w(
                            "Removed statsd subscription: subId="
                                    + activeSubscription.mSubscriptionId);
                }
                notifySubscriptionUpdated(null);
                return true;
            }

            byte[] cfgBytes = generateStatsdConfig(newConfig.callbacks.keySet());

            try {
                SubscriptionInfo activeSubscription = sActiveSubscription;
                if (activeSubscription != null && activeSubscription.mSubscriptionId > 0) {
                    if (!sSkipNativeForTesting) {
                        nativeRemoveSubscription(activeSubscription.mSubscriptionId);
                    }
                    sActiveSubscription = null;
                    sLog.w(
                            "Removed statsd subscription (previous): subId="
                                    + activeSubscription.mSubscriptionId);
                }
                /*
                 * Note on nativeAddSubscription vs sActiveSubscription assignment race:
                 * We assign sActiveSubscription after nativeAddSubscription returns the
                 * subscription ID. If native statsd dispatches initial or cached atoms
                 * immediately during nativeAddSubscription before sActiveSubscription is
                 * assigned, those initial callbacks will be dropped by onSubscriptionDataStatic.
                 * This is acceptable behavior as atom delivery during subscription setup is not
                 * guaranteed.
                 */
                int newSub =
                        sSkipNativeForTesting
                                ? sTestSubIdGenerator.getAndIncrement()
                                : nativeAddSubscription(cfgBytes, 0);
                if (newSub > 0) {
                    newConfig.mSubscriptionId = newSub;
                    sActiveSubscription = newConfig;
                    sLog.i("Active statsd subscription established: subId=" + newSub);
                    notifySubscriptionUpdated(sActiveSubscription);
                    return true;
                } else {
                    // sActiveSubscription remains null - so disabled.
                    sLog.e("Failed to establish native statsd subscription");
                    notifySubscriptionUpdated(sActiveSubscription);
                    return false;
                }
            } catch (Throwable e) {
                sLog.e("Failed to add subscription", e);
                notifySubscriptionUpdated(sActiveSubscription);
                return false;
            }
        }
    }

    private static byte[] generateStatsdConfig(Set<Integer> tags) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        CodedOutputStream cos = CodedOutputStream.newInstance(baos);
        try {
            for (int id : tags) {
                // Generate SimpleAtomMatcher
                ByteArrayOutputStream matcherBaos = new ByteArrayOutputStream();
                CodedOutputStream matcherCos = CodedOutputStream.newInstance(matcherBaos);
                matcherCos.writeInt32(FIELD_SIMPLE_ATOM_MATCHER_ATOM_ID, id);
                matcherCos.flush();
                byte[] matcherBytes = matcherBaos.toByteArray();

                // Only pushed atom supported.
                cos.writeByteArray(FIELD_SHELL_SUBSCRIPTION_PUSHED, matcherBytes);
            }
            cos.flush();
        } catch (IOException e) {
            sLog.e("Failed to generate statsd config", e);
            return new byte[0];
        }
        return baos.toByteArray();
    }

    /** Flushes the centralized statsd subscription. */
    public static void flushCachedDataAndSubscriptions() {
        if (!Flags.anomalyDetectorRuleEngine()) {
            return;
        }
        SubscriptionInfo activeSubscription = sActiveSubscription;
        if (activeSubscription != null
                && activeSubscription.mSubscriptionId > 0
                && !sSkipNativeForTesting) {
            nativeFlushSubscription(activeSubscription.mSubscriptionId);
        }
    }

    /** Returns a diagnostic dump of the tracking counters. */
    static void dump(PrintWriter pw) {
        SubscriptionInfo config = sActiveSubscription;
        if (config != null) {
            pw.println("Statsd active subscription: " + config.mSubscriptionId);
            pw.println("  Packets received: " + config.dataPackets.get());
            pw.println("  Bytes received: " + config.dataPacketsLen.get());
            pw.println("  Callbacks invoked: " + config.callbackCounter.get());
        } else {
            pw.println("No active statsd subscription.");
        }
    }

    /**
     * Returns the active configuration under test. This is used in integration tests, using the
     * shell - as such it can't be annotated with 'visible for testing'.
     */
    public static SubscriptionInfo getActiveConfigForTesting() {
        return sActiveSubscription;
    }

    /**
     * Injects test data for testing JNI integration. Used to validate the minimal callback method
     * is not leaking file descriptor or crashes.
     *
     * <p>Since statsd methods are protected by SELinux and the native code is minimal - all serious
     * testing is done with e2e tests.
     */
    @VisibleForTesting
    public static void injectTestDataForTesting(
            byte[] testData, int subscriptionId, int reason, int token) {
        if (!Flags.anomalyDetectorRuleEngine()) {
            return;
        }
        synchronized (sLock) {
            loadNative();
            if (sLoaded) {
                nativeInjectTestData(testData, subscriptionId, reason, token);
            }
        }
    }

    static final int REASON_SUBSCRIPTION_ENDED = 3;

    /** Initialize the static vm and class reference for callbacks. */
    private static native void nativeSetup();

    /**
     * Wrapper around stats_subscription.h method with the same name.
     *
     * @param subscriptionConfig protobuf encoded subscription as documented by statsd
     * @param token opaque value that will be used in callbacks to match with the subscription.
     * @return subscription ID or negative error number, as documented by statsd.
     */
    private static native int nativeAddSubscription(byte[] subscriptionConfig, int token);

    /**
     * Wrapper around the statsd_subscription.h method with no other processing.
     *
     * @param subscriptionId the number returned by nativeAddSubscription. See statsd docs.
     */
    private static native void nativeRemoveSubscription(int subscriptionId);

    /**
     * Wrapper around statsd method with no other processing.
     *
     * @param subscriptionId the active subscription ID to flush
     */
    private static native void nativeFlushSubscription(int subscriptionId);

    private static native void nativeInjectTestData(
            byte[] testData, int subscriptionId, int reason, int token);
}
