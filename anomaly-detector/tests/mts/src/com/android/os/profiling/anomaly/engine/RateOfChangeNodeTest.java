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
public class RateOfChangeNodeTest {

    @Test
    public void shouldCreateFromFactory() {
        AstNode ast =
                new AstNode.Builder(AstNode.NODE_TYPE_RATE_OF_CHANGE)
                        .addChild(
                                new AstNode.Builder(AstNode.NODE_TYPE_NUMBER)
                                        .setParameter("value", 10.0)
                                        .build())
                        .setParameter(EvaluationNodeFactory.PARAM_KEY_DURATION_MS, 10000L)
                        .setParameter(EvaluationNodeFactory.PARAM_KEY_BUCKET_SIZE_MS, 1000L)
                        .build();
        EvaluationNode node = EvaluationNodeFactory.create(ast);
        org.junit.Assert.assertTrue(node instanceof RateOfChangeNode);
        assertNotNull(node);
    }

    @Test
    public void shouldEvaluateAndAccumulate() {
        EvaluationContext ctx1 =
                new TestEvaluationContext(new FlexibleData(1000, 101, new Bundle()));
        EvaluationContext ctx2 =
                new TestEvaluationContext(new FlexibleData(2000, 101, new Bundle()));
        EvaluationContext ctx3 =
                new TestEvaluationContext(new FlexibleData(3000, 101, new Bundle()));

        EvaluationNode mockChild = mock(EvaluationNode.class);
        when(mockChild.evaluate(ctx1)).thenReturn(10.0);
        when(mockChild.evaluate(ctx2)).thenReturn(50.0);
        when(mockChild.evaluate(ctx3)).thenReturn(20.0);

        RateOfChangeNode node = new RateOfChangeNode(mockChild, 10000L, 1000L);

        // At timestamp 1000, value 10.0
        Object firstEval = node.evaluate(ctx1);
        assertEquals(0.0, (Double) firstEval, 0.001);

        // At timestamp 2000, value 50.0. Rate = (50 - 10) / (2000 - 1000) = 40 / 1000 = 0.04
        Object secondEval = node.evaluate(ctx2);
        assertEquals(0.04, (Double) secondEval, 0.001);

        // At timestamp 3000, value 20.0. Rate = (20 - 10) / (3000 - 1000) = 10 / 2000 = 0.005
        Object thirdEval = node.evaluate(ctx3);
        assertEquals(0.005, (Double) thirdEval, 0.001);
    }

    @Test
    public void evaluate_childReturnsNull_doesNotCrash() {
        EvaluationContext ctx = mock(EvaluationContext.class);
        EvaluationNode mockChild = mock(EvaluationNode.class);
        when(mockChild.evaluate(any())).thenReturn(null);

        RateOfChangeNode node = new RateOfChangeNode(mockChild, 1000L, 100L);
        Object result = node.evaluate(ctx);
        assertNull(result);
    }

    @Test
    public void evaluate_childReturnsFalse_doesNotCrash() {
        EvaluationContext ctx = mock(EvaluationContext.class);
        EvaluationNode mockChild = mock(EvaluationNode.class);
        when(mockChild.evaluate(any())).thenReturn(false);

        RateOfChangeNode node = new RateOfChangeNode(mockChild, 1000L, 100L);
        Object result = node.evaluate(ctx);
        assertNull(result);
    }
}
