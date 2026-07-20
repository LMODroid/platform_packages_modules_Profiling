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

import android.annotation.Nullable;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import android.os.ProfilingManager;
import android.os.UserHandle;
import android.util.SparseArray;

import com.android.internal.annotations.VisibleForTesting;
import com.android.modules.utils.BasicShellCommandHandler;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Shell command handler for ProfilingService. */
public class ProfilingShellCommand extends BasicShellCommandHandler {
    private static final String TAG_SHELL = "shell";

    private static final int KEY_USER = 1;
    private static final int KEY_DURATION = 2;
    private static final int KEY_SOURCES = 3;

    private final ProfilingService mService;

    public ProfilingShellCommand(ProfilingService service) {
        mService = service;
    }

    @Override
    public int onCommand(String cmd) {
        if (cmd == null) {
            return handleDefaultCommands(cmd);
        }

        int callingUid = getCallingUid();
        if (callingUid != Process.ROOT_UID && callingUid != Process.SHELL_UID) {
            getErrPrintWriter()
                    .println(
                            "Permission Denial: profiling shell commands"
                                    + " are not accessible from this caller");
            return -1;
        }

        PrintWriter pw = getOutPrintWriter();
        try {
            return switch (cmd) {
                case "add-trigger" -> runAddTrigger(pw);
                case "trigger" -> runTrigger(pw);
                case "request-profiling" -> requestProfiling(pw);
                case "clear-queue" -> clearQueue(pw);
                case "enable-logs" -> runEnableLogs(pw);
                case "enable-long-dumpsys" -> runEnableLongDumpsys(pw);
                default -> handleDefaultCommands(cmd);
            };
        } catch (Exception e) {
            pw.println("Exception: " + e.getMessage());
            e.printStackTrace(pw);
            return -1;
        }
    }

    private static final class TargetPackage {
        final String mPackageName;
        final int mUid;

        TargetPackage(String packageName, int uid) {
            mPackageName = packageName;
            mUid = uid;
        }
    }

    /**
     * Resolves the target package given a package name and optional user ID, defaulting to current
     * user if not provided.
     */
    @Nullable
    private TargetPackage getTargetPackage(
            @Nullable String packageName, @Nullable String userIdStr) {
        int userId = userIdStr != null ? Integer.parseInt(userIdStr) : UserHandle.myUserId();

        int uid;
        try {
            uid =
                    mService.getContext()
                            .createContextAsUser(UserHandle.of(userId), 0)
                            .getPackageManager()
                            .getPackageUid(packageName, 0);
        } catch (PackageManager.NameNotFoundException e) {
            getErrPrintWriter()
                    .println("Error: Package " + packageName + " not found for user " + userId);
            return null;
        }
        return new TargetPackage(packageName, uid);
    }

    /** Adds a profiling trigger for a package. */
    @VisibleForTesting
    public int runAddTrigger(PrintWriter pw) {
        String triggerStr = getNextArgRequired();
        int triggerType = Integer.parseInt(triggerStr);

        String packageNameStr = getNextArgRequired();

        SparseArray<String> optionalArgs = readOptionalArgsFromShell();

        TargetPackage target = getTargetPackage(packageNameStr, optionalArgs.get(KEY_USER));
        if (target == null) {
            return -1;
        }

        pw.println(
                "Adding trigger "
                        + triggerType
                        + " for "
                        + target.mPackageName
                        + " (uid "
                        + target.mUid
                        + ")");
        mService.addTrigger(target.mUid, target.mPackageName, triggerType, 0);
        return 0;
    }

    /** Triggers a profiling session. */
    @VisibleForTesting
    public int runTrigger(PrintWriter pw) {
        String triggerStr = getNextArgRequired();
        int triggerType = Integer.parseInt(triggerStr);

        String packageNameStr = getNextArgRequired();

        SparseArray<String> optionalArgs = readOptionalArgsFromShell();

        TargetPackage target = getTargetPackage(packageNameStr, optionalArgs.get(KEY_USER));
        if (target == null) {
            return -1;
        }

        pw.println(
                "Triggering "
                        + triggerType
                        + " for "
                        + target.mPackageName
                        + " (uid "
                        + target.mUid
                        + ")");
        mService.processTriggerInternal(
                target.mUid, target.mPackageName, triggerType, TAG_SHELL, null);
        return 0;
    }

    /** Requests a profiling session. */
    @VisibleForTesting
    public int requestProfiling(PrintWriter pw) {
        String profilingStr = getNextArgRequired();
        int profilingType = Integer.parseInt(profilingStr);

        String packageNameStr = getNextArgRequired();

        SparseArray<String> optionalArgs = readOptionalArgsFromShell();

        TargetPackage target = getTargetPackage(packageNameStr, optionalArgs.get(KEY_USER));
        if (target == null) {
            return -1;
        }

        String durationString = optionalArgs.get(KEY_DURATION);

        Bundle params = new Bundle();
        if (profilingType == ProfilingManager.PROFILING_TYPE_JAVA_HEAP_DUMP) {
            if (durationString != null) {
                pw.println("Warning: Duration is not supported for Java heap dumps. Ignoring.");
            }
        } else {
            int durationMs = 60 * 1000;
            if (durationString != null) {
                try {
                    durationMs = Integer.parseInt(durationString);
                } catch (NumberFormatException e) {
                    pw.println(
                            "Error: Invalid duration format. Using default " + durationMs + " ms.");
                }
            }
            params.putInt("KEY_DURATION_MS", durationMs);
        }

        String sourcesString = optionalArgs.get(KEY_SOURCES);
        if (sourcesString != null
                && profilingType == ProfilingManager.PROFILING_TYPE_SYSTEM_TRACE) {
            int[] sources = parseSystemTraceSources(sourcesString, pw);
            if (sources == null) {
                return -1;
            }
            params.putIntArray(ProfilingManager.KEY_SYSTEM_TRACE_SOURCES, sources);
        }

        String durationLog =
                params.containsKey("KEY_DURATION_MS")
                        ? " with duration " + params.getInt("KEY_DURATION_MS") + " ms"
                        : "";

        pw.println(
                "Requesting "
                        + profilingType
                        + " for "
                        + target.mPackageName
                        + " (uid "
                        + target.mUid
                        + ")"
                        + durationLog);

        final UUID key = UUID.randomUUID();

        mService.requestProfilingInternal(
                profilingType,
                params,
                TAG_SHELL,
                key.getMostSignificantBits(),
                key.getLeastSignificantBits(),
                target.mPackageName,
                target.mUid,
                System.currentTimeMillis());
        return 0;
    }

    @Nullable
    private static int[] parseSystemTraceSources(String sourcesString, PrintWriter pw) {
        String[] parts = sourcesString.split(",");
        List<Integer> sourceList = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.trim().toLowerCase(Locale.ROOT);
            if (trimmed.isEmpty()) {
                continue;
            }
            Integer sourceId = parseSystemTraceSource(trimmed);
            if (sourceId == null) {
                pw.println("Error: Unknown source '" + part.trim() + "'.");
                return null;
            }
            sourceList.add(sourceId);
        }
        int[] sources = new int[sourceList.size()];
        for (int i = 0; i < sourceList.size(); i++) {
            sources[i] = sourceList.get(i);
        }
        return sources;
    }

    @Nullable
    private static Integer parseSystemTraceSource(String s) {
        return switch (s) {
            case "activity_manager" -> ProfilingManager.SOURCE_ACTIVITY_MANAGER;
            case "android_runtime" -> ProfilingManager.SOURCE_ANDROID_RUNTIME;
            case "bionic_library" -> ProfilingManager.SOURCE_BIONIC_LIBRARY;
            case "binder_ipc" -> ProfilingManager.SOURCE_BINDER_IPC;
            case "view_system" -> ProfilingManager.SOURCE_VIEW_SYSTEM;
            case "input" -> ProfilingManager.SOURCE_INPUT;
            case "graphics" -> ProfilingManager.SOURCE_GRAPHICS;
            default -> null;
        };
    }

    private SparseArray<String> readOptionalArgsFromShell() {
        SparseArray<String> args = new SparseArray<String>();
        String arg = null;
        while ((arg = getNextOption()) != null) {
            switch (arg) {
                case "--user":
                case "-u":
                    args.put(KEY_USER, getNextArgRequired());
                    break;
                case "--duration":
                case "-d":
                    args.put(KEY_DURATION, getNextArgRequired());
                    break;
                case "--sources":
                case "-s":
                    args.put(KEY_SOURCES, getNextArgRequired());
                    break;
                default:
                    getErrPrintWriter().println("Error: Unknown argument " + arg);
                    break;
            }
        }
        return args;
    }

    /** Clears the store of profiling results which are completed and pending delivery. */
    @VisibleForTesting
    public int clearQueue(PrintWriter pw) {
        pw.println("Clearing the queue...");
        mService.clearPendingProfilingResultStore();
        pw.println("Queue cleared.");
        return 0;
    }

    private int runEnableLongDumpsys(PrintWriter pw) {
        String arg = getNextArgRequired();
        boolean enable;
        if ("true".equalsIgnoreCase(arg)) {
            enable = true;
        } else if ("false".equalsIgnoreCase(arg)) {
            enable = false;
        } else {
            pw.println("Invalid argument: " + arg + ". Expected 'true' or 'false'.");
            return -1;
        }

        try {
            mService.setLongDumpsysEnabled(enable);
            pw.println("Long dumpsys " + (enable ? "enabled" : "disabled") + ".");
        } catch (Exception e) {
            pw.println("Failed to set long dumpsys: " + e.getMessage());
            return -1;
        }
        return 0;
    }

    private int runEnableLogs(PrintWriter pw) {
        String arg = getNextArgRequired();
        boolean enable;
        if ("true".equalsIgnoreCase(arg)) {
            enable = true;
        } else if ("false".equalsIgnoreCase(arg)) {
            enable = false;
        } else {
            pw.println("Invalid argument: " + arg + ". Expected 'true' or 'false'.");
            return -1;
        }

        try {
            setLogsEnabled(enable);
        } catch (Exception e) {
            pw.println("Failed to set profiling logging: " + e.getMessage());
            return -1;
        }
        return 0;
    }

    /**
     * Sets whether profiling debug logging is enabled.
     *
     * @param enable {@code true} to enable logs, {@code false} to disable.
     * @throws Exception if system property cannot be set.
     */
    @VisibleForTesting
    public void setLogsEnabled(boolean enable) throws Exception {
        mService.setDebugLogsEnabled(enable);
        ProcessBuilder pb =
                new ProcessBuilder(
                        "setprop", "debug.profiling.enable_logs", String.valueOf(enable));
        pb.start();
    }

    @Override
    public void onHelp() {
        PrintWriter pw = getOutPrintWriter();
        pw.println("Profiling service commands:");
        pw.println("  help");
        pw.println("    Print this help text.");
        pw.println("  add-trigger <trigger_type> <package_name> [--user user_id]");
        pw.println("    Add a profiling trigger for the package.");
        pw.println("  trigger <trigger_type> <package_name> [--user user_id]");
        pw.println("    Trigger a profiling session using \"shell\" as the tag.");
        pw.println(
                "  request-profiling <profiling_type> <package_name> [--user user_id] [--duration"
                        + " duration_ms] [--sources sources]");
        pw.println("    Request a profiling session using \"shell\" as the tag.");
        pw.println("    Supported profiling_type values:");
        pw.println("      1: Java Heap Dump (duration not supported)");
        pw.println("      2: Heap Profile (duration supported)");
        pw.println("      3: Stack Sampling (duration supported)");
        pw.println("      4: System Trace (duration supported)");
        pw.println("    Note: The default duration when triggered via shell is 60 seconds for");
        pw.println("          types supporting duration. You can customize this with --duration.");
        pw.println("          Setting a duration is recommended as there is no ability to stop");
        pw.println("          the session manually when using this flow.");
        pw.println("    --sources (System Trace only): Comma-separated list of trace sources.");
        pw.println("      Supported values:");
        pw.println("        activity_manager: Activity Manager events");
        pw.println("        android_runtime: Android Runtime events");
        pw.println("        bionic_library: Bionic C library events");
        pw.println("        binder_ipc: Binder IPC events");
        pw.println("        view_system: View system events");
        pw.println("        input: Input events");
        pw.println("        graphics: Graphics / rendering events");
        pw.println("  clear-queue");
        pw.println(
                "    Clear the store of profiling results which are completed and pending"
                        + " delivery.");
        pw.println("  enable-logs <true|false>");
        pw.println("    Enable or disable debug logging.");
        pw.println("  enable-long-dumpsys <true|false>");
        pw.println(
                "    Enable or disable long-term dumpsys collection (increases buffer size and"
                        + " retention age).");
        pw.println(
                "Note: Argument order is strict for required arguments, but not for optional"
                        + " arguments.");
    }

    @VisibleForTesting
    public int getCallingUid() {
        return Binder.getCallingUid();
    }
}
