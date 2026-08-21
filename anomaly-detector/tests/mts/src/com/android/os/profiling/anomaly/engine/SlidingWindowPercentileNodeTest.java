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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.os.profiling.anomaly.collector.FlexibleData;
import com.android.os.profiling.anomaly.core.AstNode;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class SlidingWindowPercentileNodeTest {

    @Test
    public void shouldCreateFromFactory() {
        AstNode ast =
                new AstNode.Builder(AstNode.NODE_TYPE_SLIDING_WINDOW_PERCENTILE)
                        .addChild(
                                new AstNode.Builder(AstNode.NODE_TYPE_NUMBER)
                                        .setParameter("value", 10.0)
                                        .build())
                        .setParameter(EvaluationNodeFactory.PARAM_KEY_DURATION_MS, 10000L)
                        .setParameter(EvaluationNodeFactory.PARAM_KEY_BUCKET_SIZE_MS, 1000L)
                        .setParameter(EvaluationNodeFactory.PARAM_KEY_PERCENTILE, 95.0)
                        .build();
        EvaluationNode node = EvaluationNodeFactory.create(ast);
        org.junit.Assert.assertTrue(node instanceof SlidingWindowPercentileNode);
        assertNotNull(node);
    }

    @Test
    public void shouldEvaluateAndAccumulate() {
        EvaluationNode child = new NumberNode(10.0);
        SlidingWindowPercentileNode node =
                new SlidingWindowPercentileNode(child, 95.0, 10000L, 1000L);

        TestEvaluationContext ctx1 =
                new TestEvaluationContext(new FlexibleData(1000, 101, new Bundle()));
        TestEvaluationContext ctx2 =
                new TestEvaluationContext(new FlexibleData(2000, 101, new Bundle()));

        // At timestamp 1000, we add value 10.0. The state tracks it.
        Object firstEval = node.evaluate(ctx1);
        assertEquals(10.0, (Double) firstEval, 0.001);

        // At timestamp 2000, we add another 10.0.
        Object secondEval = node.evaluate(ctx2);
        assertEquals(10.0, (Double) secondEval, 0.001);
    }

    @Test
    public void evaluate_childReturnsNull_doesNotCrash() {
        EvaluationContext ctx = mock(EvaluationContext.class);
        EvaluationNode mockChild = mock(EvaluationNode.class);
        when(mockChild.evaluate(any())).thenReturn(null);

        SlidingWindowPercentileNode node =
                new SlidingWindowPercentileNode(mockChild, 50.0, 1000L, 100L);
        Object result = node.evaluate(ctx);
        assertNull(result);
    }

    @Test
    public void evaluate_childReturnsFalse_doesNotCrash() {
        EvaluationContext ctx = mock(EvaluationContext.class);
        EvaluationNode mockChild = mock(EvaluationNode.class);
        when(mockChild.evaluate(any())).thenReturn(false);

        SlidingWindowPercentileNode node =
                new SlidingWindowPercentileNode(mockChild, 50.0, 1000L, 100L);
        Object result = node.evaluate(ctx);
        assertNull(result);
    }
}
