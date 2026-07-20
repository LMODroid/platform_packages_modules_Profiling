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

package com.android.os.profiling.anomaly.handler;

import android.annotation.Hide;
import android.app.ApplicationExitInfo;
import android.os.Process;
import android.os.UserHandle;
import android.text.TextUtils;

import com.android.os.profiling.anomaly.attribute.SummaryAttribute;
import com.android.os.profiling.anomaly.attribute.UidAttribute;
import com.android.os.profiling.anomaly.core.AnomalyHandler;
import com.android.os.profiling.anomaly.core.AnomalyReport;
import com.android.os.profiling.anomaly.util.LogUtil;
import com.android.os.profiling.anomaly.wrapper.SystemServiceFetcher;
import com.android.server.am.ActivityManagerLocal;

import java.util.Objects;

/**
 * Handler class for force-killing an application when an anomaly is detected.
 *
 * <p>Note: Registration is guarded by the mainline module flag
 * {@link android.os.profiling.anomaly.beta.flags.Flags#anomalyDetectorRuleEngine()}, while actual treatment execution is additionally
 * guarded by the platform flag {@link android.app.Flags#anomalyTreatmentsPlatform()}. If the
 * mainline flag is {@code true} but the platform flag is {@code false}, this handler will be
 * invoked but will exit gracefully after logging without taking action.
 */
@Hide
public final class KillAnomalyHandler implements AnomalyHandler {
    private static final LogUtil sLog = new LogUtil("KillAnomalyHandler");

    private final SystemServiceFetcher mSystemServiceFetcher;

    public KillAnomalyHandler(SystemServiceFetcher systemServiceFetcher) {
        mSystemServiceFetcher =
                Objects.requireNonNull(systemServiceFetcher, "systemServiceFetcher cannot be null");
    }

    @Override
    public void execute(AnomalyReport report) {
        if (!android.app.Flags.anomalyTreatmentsPlatform()) {
            sLog.w("Platform flag anomaly_treatments_platform is not enabled");
            return;
        }

        final ActivityManagerLocal amLocal = mSystemServiceFetcher.getActivityManagerLocal();
        if (amLocal == null) {
            sLog.e("ActivityManagerLocal is not available");
            return;
        }

        final UidAttribute uidAttribute = report.get(UidAttribute.class);
        if (uidAttribute == null) {
            sLog.e("Received AnomalyReport without UID Attribute");
            return;
        }
        final int uid = uidAttribute.uid();
        if (UserHandle.getAppId(uid) < Process.FIRST_APPLICATION_UID) {
            sLog.w("Skipping kill treatment for system UID: " + uid);
            return;
        }

        final SummaryAttribute summaryAttribute = report.get(SummaryAttribute.class);
        final String message =
                (summaryAttribute != null && !TextUtils.isEmpty(summaryAttribute.summary()))
                        ? summaryAttribute.summary()
                        : "Critical resource abuse detected for UID " + uid;
        sLog.w("Killing application for uid: " + uid);
        amLocal.killApplication(
                uid,
                /* pid= */ 0,
                message,
                ApplicationExitInfo.REASON_ANOMALY);
    }
}
