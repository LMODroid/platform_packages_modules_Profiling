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

package com.android.os.profiling.anomaly.engine;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.res.Resources;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;
import android.util.DisplayMetrics;

import com.android.internal.annotations.VisibleForTesting;
import com.android.os.profiling.anomaly.core.AstNode;

import java.util.Objects;

/**
 * Leaf AST node that resolves a system constant value.
 *
 * <p>SystemConstantNode represents static environment and device properties (e.g., total device
 * RAM, total screen pixels, SDK version) identified by the {@link AstNode#PARAM_KEY_NAME}
 * parameter.
 */
@Hide
public final class SystemConstantNode extends EvaluationNode {
    @VisibleForTesting
    static final String SYS_DEVICE_TOTAL_MEMORY_MB = "sys.device.total_memory_mb";
    @VisibleForTesting
    static final String SYS_DEVICE_SCREEN_TOTAL_PIXELS = "sys.device.screen_total_pixels";
    @VisibleForTesting
    static final String SYS_ANDROID_SDK_VERSION = "sys.android.sdk_version";

    private final Object mValue;

    private SystemConstantNode(@NonNull String name) {
        mValue = getSystemConstantValue(Objects.requireNonNull(name));
    }

    static SystemConstantNode from(@NonNull AstNode astNode) {
        EvaluationNodeFactory.validateChildCount(astNode, 0);
        String name =
                EvaluationNodeFactory.getParamString(astNode, AstNode.PARAM_KEY_NAME);
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException(
                    "SYSTEM_CONSTANT node requires non-empty 'name' parameter");
        }
        return new SystemConstantNode(name);
    }

    @Override
    @Nullable
    public Object evaluate(@NonNull EvaluationContext ctx) {
        return mValue;
    }

    /**
     * Resolves the value of a system constant by name.
     *
     * @param name The system constant key (e.g. "sys.device.total_memory_mb").
     * @return The resolved constant value, or {@code null} if the constant is unrecognized.
     */
    @Nullable
    private static Object getSystemConstantValue(@NonNull String name) {
        return switch (name) {
            case SYS_DEVICE_TOTAL_MEMORY_MB -> {
                long pages = Os.sysconf(OsConstants._SC_PHYS_PAGES);
                long pageSize = Os.sysconf(OsConstants._SC_PAGE_SIZE);
                if (pages <= 0 || pageSize <= 0) {
                    yield null;
                }
                yield (pages * pageSize) / (1024L * 1024L);
            }
            case SYS_DEVICE_SCREEN_TOTAL_PIXELS -> {
                DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
                yield (long) dm.widthPixels * dm.heightPixels;
            }
            case SYS_ANDROID_SDK_VERSION -> Build.VERSION.SDK_INT;
            default -> null;
        };
    }
}

