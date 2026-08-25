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

import static com.android.os.profiling.anomaly.core.AstNode.NODE_TYPE_IS_NULL;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.astNode;
import static com.android.os.profiling.anomaly.engine.AstTestUtils.literalNode;

import static com.google.common.truth.Truth.assertThat;

import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;

@RunWith(AndroidJUnit4.class)
public class IsNullNodeTest {

    private final EvaluationContext mCtx = Mockito.mock(EvaluationContext.class);

    @Test
    public void evaluate_isNullNode() {
        IsNullNode nodeNull = new IsNullNode(NullNode.INSTANCE);
        assertThat(nodeNull.evaluate(mCtx)).isEqualTo(true);

        IsNullNode nodeNotNull = IsNullNode.from(astNode(NODE_TYPE_IS_NULL, literalNode(5)));
        assertThat(nodeNotNull.evaluate(mCtx)).isEqualTo(false);
    }
}
