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

package com.android.os.profiling.anomaly;

import com.android.internal.annotations.VisibleForTesting;
import com.android.modules.utils.BasicShellCommandHandler;
import com.android.os.profiling.anomaly.internal.StatsdWrapper;
import com.android.os.profiling.anomaly.ratelimiter.ProfilingRateLimiter;
import com.android.os.profiling.anomaly.util.LogUtil;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class AnomalyDetectorShellCommandHandler extends BasicShellCommandHandler {
    private static final LogUtil sLog = new LogUtil("AnomalyDetectorShellCommandHandler");

    @VisibleForTesting
    static final String FULL_BINDER_SPAM_DETECTION = "full-binder-spam-detection";

    @VisibleForTesting
    static final String RATE_LIMITER_COMMAND = "rate-limiter";

    @VisibleForTesting static final String ENABLE_RATE_LIMITER = "--enable";

    @VisibleForTesting static final String DISABLE_RATE_LIMITER = "--disable";

    @VisibleForTesting static final String FLUSH_COMMAND = "flush";
    @VisibleForTesting static final String ATOMS_COMMAND = "atoms";

    public static final String STOP_ENABLING = "--stopEnabling";
    private final Path mAnomalyServiceDir;
    private final ProfilingRateLimiter mRateLimiter;

    AnomalyDetectorShellCommandHandler(Path anomalyServiceDir, ProfilingRateLimiter rateLimiter) {
        mAnomalyServiceDir = anomalyServiceDir;
        mRateLimiter = rateLimiter;
    }

    @Override
    public int onCommand(String cmd) {
        if (cmd == null) {
            return handleDefaultCommands(cmd);
        }
        if (cmd.equals(FULL_BINDER_SPAM_DETECTION)) {
            return onFullBinderSpamDetection();
        }
        if (cmd.equals(RATE_LIMITER_COMMAND)) {
            return onRateLimiter();
        }
        if (cmd.equals(FLUSH_COMMAND)) {
            return onFlush();
        }
        if (cmd.equals(ATOMS_COMMAND)) {
            return onAtoms();
        }
        return handleDefaultCommands(cmd);
    }

    /**
     * "flush" command is used to flush any pending data in sources that may buffer for performance
     * reasons. Primary use is in tests and troubleshooting, to avoid longer waits. It does not
     * return anything, and currently is only used with the statsd source - as more buffered sources
     * are added it should flush all.
     */
    private int onFlush() {
        StatsdWrapper.flushCachedDataAndSubscriptions();
        return 0;
    }

    /**
     * "atoms" command configures statsd to send anomaly detector a list of atoms, specified using
     * their integer IDs. It is primarily used for testing and troubleshooting - and has a similar
     * behavior (and use) with the equivalent command in statsd.
     *
     * <p>After updating the subscription the command will stream all received atom in a raw form,
     * with a 'keepalive' message inserted periodically - this is optimized for tests that verify
     * the behavior of the statsd integration.
     *
     * <p>This is not a substitute or duplication of 'cmd stats' - only intended for verifying the
     * integration and test automation.
     *
     * <p>For reliable testing, this removes all active subscriptions at startup and after the
     * command is closed - a rule update can be used to restore the old config. Only use this in
     * tests and to verify a specific atom is received.
     */
    private int onAtoms() {
        String arg = getNextArg();

        if ("--stats".equals(arg)) {
            PrintWriter pw = getOutPrintWriter();
            StatsdWrapper.SubscriptionInfo activeSub = StatsdWrapper.getActiveConfigForTesting();
            if (activeSub != null) {
                pw.println("Active Subscription ID: " + activeSub.getSubscriptionId());
                pw.println("Atoms subscribed: " + activeSub.callbacks.keySet());
                pw.println("Packets received: " + activeSub.dataPackets.get());
                pw.println("Bytes received: " + activeSub.dataPacketsLen.get());
                pw.println("Callbacks invoked: " + activeSub.callbackCounter.get());
            } else {
                pw.println("No active statsd subscription.");
            }
            return 0;
        }

        List<Integer> atomIds = new ArrayList<>();
        while (arg != null) {
            try {
                atomIds.add(Integer.parseInt(arg));
            } catch (NumberFormatException e) {
                getErrPrintWriter().println("Invalid atom ID: " + arg);
                return -1;
            }
            arg = getNextArg();
        }

        if (atomIds.isEmpty()) {
            StatsdWrapper.updateSubscription(null);
            getOutPrintWriter().println("Cleaned up all shell atoms.");
            return 0;
        }

        return registerAtoms(atomIds);
    }

    private int registerAtoms(List<Integer> atomIds) {
        BlockingQueue<Integer> queue = new LinkedBlockingQueue<>();
        StatsdWrapper.StatsdCallback callback =
                (id, entry) -> {
                    queue.offer(id);
                };

        Map<Integer, Set<StatsdWrapper.StatsdCallback>> callbacks = new HashMap<>();
        for (int atomId : atomIds) {
            callbacks.computeIfAbsent(atomId, k -> new HashSet<>()).add(callback);
        }
        StatsdWrapper.SubscriptionInfo config = new StatsdWrapper.SubscriptionInfo(callbacks);
        StatsdWrapper.updateSubscription(config);

        PrintWriter pw = getOutPrintWriter();
        pw.println("Subscribed to atoms: " + atomIds + ". Waiting for events...");
        pw.flush();

        try {
            while (true) {
                Integer atomId = queue.poll(1000, TimeUnit.MILLISECONDS);
                if (atomId != null) {
                    pw.println("Atom received: " + atomId);
                } else {
                    pw.println("Keep-alive");
                }
                pw.flush();
                if (pw.checkError()) {
                    break;
                }
            }
        } catch (InterruptedException e) {
            sLog.w("Shell atoms command interrupted", e);
        } finally {
            // Note: This shell command is intended only for development debugging and testing.
            // Using a global singleton subscription (StatsdWrapper.updateSubscription) means
            // concurrent executions of this command or tests could overwrite/tear down each
            // other's subscriptions. Resolving this would require implementing a full multiplexing
            // layer to merge concurrent subscription requests, which is too complex and not
            // warranted given the test/debug-only usage of this command.
            StatsdWrapper.updateSubscription(null);
            pw.println("Subscription Stats:");
            pw.println("  Packets: " + config.dataPackets.get());
            pw.println("  Bytes: " + config.dataPacketsLen.get());
            pw.println("  Callbacks: " + config.callbackCounter.get());
        }
        return 0;
    }

    private int onFullBinderSpamDetection() {
        if (mAnomalyServiceDir == null) {
            getErrPrintWriter().println("Command failed. Could not find the directory for config!");
            return -1;
        }
        Path alwaysMonitorBinderToSystemServerConfig =
                mAnomalyServiceDir.resolve(
                        AnomalyDetectorService.FULL_BINDER_SPAM_DETECTION_CONFIG_FILE_NAME);

        if (STOP_ENABLING.equals(getNextOption())) {
            try {
                Files.delete(alwaysMonitorBinderToSystemServerConfig);
                getOutPrintWriter()
                        .println(
                                "Success! Full binder spam detection will not be enabled after"
                                        + " reboot.");
            } catch (NoSuchFileException e) {
                getOutPrintWriter().println("No need to stop enabling full binder spam detection.");
            } catch (IOException e) {
                sLog.e("Failed to delete the config file!", e);
                getErrPrintWriter()
                        .println("Failed! Could not stop enabling full binder spam detection.");
                return -1;
            }
            return 0;
        }

        try {
            Files.createFile(alwaysMonitorBinderToSystemServerConfig);
        } catch (FileAlreadyExistsException ignored) {
            // File already exists, we are good.
        } catch (IOException e) {
            sLog.e("Failed to create the config file!", e);
            getErrPrintWriter().println("Failed!. Could not create the config file");
            return -1;
        }
        getOutPrintWriter()
                .println(
                        "Success! Reboot your device to detect binder spam for all transactions"
                                + " made to system server.");
        return 0;
    }

    private int onRateLimiter() {
        String nextOption = getNextOption();
        if (nextOption == null) {
            getErrPrintWriter().println("Please specify --enable or --disable for rate limiter.");
            return -1;
        }

        if (ENABLE_RATE_LIMITER.equals(nextOption)) {
            mRateLimiter.setRateLimiterEnabled(/* enabled= */ true);
            getOutPrintWriter().println("Rate limiter enabled.");
        } else if (DISABLE_RATE_LIMITER.equals(nextOption)) {
            mRateLimiter.setRateLimiterEnabled(/* enabled= */ false);
            getOutPrintWriter().println("Rate limiter disabled.");
        } else {
            getErrPrintWriter().println("Invalid option for rate limiter.");
            return -1;
        }
        return 0;
    }

    @Override
    public void onHelp() {
        PrintWriter pw = getOutPrintWriter();
        pw.println("Anomaly Detector (anomaly_detector) commands:");
        pw.println("  help or -h");
        pw.println("    Print this help text");
        pw.println("  rate-limiter <--enable | --disable>");
        pw.println("    Enable or disable the rate limiter for anomaly detection.");
        pw.println("    The argument is required and must be either --enable or --disable.");
        pw.println("    This setting will be reset to enabled after reboot.");
        pw.println("  full-binder-spam-detection [--stopEnabling]");
        pw.println("    After reboot, enable full ability to detect binder spam anomaly.");
        pw.println("    Re-run this command for successive reboots.");
        pw.println("    Use the optional argument to stop enabling after reboot.");
        pw.println("  atoms ATOM_ID1 ATOM_ID2");
        pw.println("    Enable atom watching for testing. Empty list will disable.");
        pw.println("  flush");
        pw.println("    Flush buffered data sources.");
    }
}
