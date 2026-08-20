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

import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.literalNode;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Exception tests for {@link MathNode}.
 *
 * <p>These tests are kept in a separate class because the main {@link MathNodeTest} is a
 * Parameterized test suite. Including non-parameterized tests in the main suite would cause them to
 * be redundantly executed for every set of parameters.
 */
@RunWith(AndroidJUnit4.class)
public class MathNodeExceptionTest {

    @Test(expected = IllegalArgumentException.class)
    public void from_invalidOp_throwsException() {
        MathNode.from(astNode(999, literalNode(1.0), literalNode(1.0)));
    }
}
