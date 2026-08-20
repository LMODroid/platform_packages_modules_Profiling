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
import static org.junit.Assert.assertNull;

import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.os.profiling.anomaly.collector.FlexibleData;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class StatefulEvaluationNodeTest {

    @Test
    public void shouldUidPartitioning() {
        // Child node evaluates to 10
        EvaluationNode child = new NumberNode(10.0);
        SlidingWindowSumNode sumNode = new SlidingWindowSumNode(child, 10000, 1000);

        // EvaluationContext mock
        TestEvaluationContext ctx1 =
                new TestEvaluationContext(new FlexibleData(1000, 101, new Bundle()));
        TestEvaluationContext ctx2 =
                new TestEvaluationContext(new FlexibleData(1000, 102, new Bundle()));
        TestEvaluationContext ctx1_later =
                new TestEvaluationContext(new FlexibleData(2000, 101, new Bundle()));

        // UID 101 adds 10
        assertEquals(10.0, (Double) sumNode.evaluate(ctx1), 0.001);

        // UID 102 adds 10 (independent state)
        assertEquals(10.0, (Double) sumNode.evaluate(ctx2), 0.001);

        // UID 101 adds another 10 -> total 20
        assertEquals(20.0, (Double) sumNode.evaluate(ctx1_later), 0.001);
    }

    private static final class MockStateful extends StatefulEvaluationNode<Double> {
        MockStateful() {
            super(100);
        }

        @Override
        protected Double createState() {
            return 0.0;
        }

        @Override
        protected Object evaluateState(
                Double state, Object childResult, EvaluationContext ctx, long ts) {
            return null;
        }
    }

    @Test
    public void evaluate_flexibleDataNull_returnsNull() {
        MockStateful node = new MockStateful();
        TestEvaluationContext ctx = new TestEvaluationContext(null);
        assertNull(node.evaluate(ctx));
    }

    @Test
    public void evaluate_preEvaluateChild_baseImplementationReturnsNull() {
        MockStateful node = new MockStateful();
        TestEvaluationContext ctx =
                new TestEvaluationContext(new FlexibleData(1000, 101, new android.os.Bundle()));
        assertNull(node.preEvaluateChild(ctx));
    }
}
