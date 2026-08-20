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

import static com.android.os.profiling.anomaly.engine.AstTestUtils.literalNode;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

/**
 * Exception tests for {@link RelationalNode}.
 *
 * <p>These tests are kept in a separate class because the main {@link RelationalNodeTest} is a
 * Parameterized test suite. Including non-parameterized tests in the main suite would cause them to
 * be redundantly executed for every set of parameters.
 */
@RunWith(AndroidJUnit4.class)
public class RelationalNodeExceptionTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    @Test(expected = IllegalStateException.class)
    public void evaluate_invalidOp() {
        RelationalNode node =
                new RelationalNode(
                        999,
                        EvaluationNodeFactory.create(literalNode(1.0)),
                        EvaluationNodeFactory.create(literalNode(1.0)));
        node.evaluate(mCtx);
    }
}
