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

import static com.google.common.truth.Truth.assertThat;

import android.os.Bundle;

import androidx.test.runner.AndroidJUnit4;

import com.android.os.profiling.anomaly.collector.SignalCollectorData;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Set;

@RunWith(AndroidJUnit4.class)
public class CollectionNodesTest {

    private final EvaluationContext mCtx =
            new EvaluationContext() {
                @Override
                public Object interpolate(String template) {
                    return null;
                }

                @Override
                public void putIntoBundle(Bundle b, String k, Object v) {}

                @Override
                public Bundle getSignalPayload(String sourceAlias, Bundle queryParams) {
                    return null;
                }

                @Override
                public Long getSignalTimestamp(String sourceAlias, Bundle queryParams) {
                    return null;
                }

                @Override
                public SignalCollectorData getTriggerData() {
                    return null;
                }
            };

    @Test
    public void testCollectionNode() {
        CollectionNode node = new CollectionNode(List.of(new ConstNode(1), new ConstNode("two")));
        Object result = node.evaluate(mCtx);
        assertThat(result).isInstanceOf(List.class);
        List<?> list = (List<?>) result;
        assertThat(list).hasSize(2);
        assertThat(list.get(0)).isEqualTo(1);
        assertThat(list.get(1)).isEqualTo("two");
    }

    @Test
    public void testInNode_withList() {
        EvaluationNode coll = new ConstNode(List.of(1.0, 2.0, 3.0));
        InNode nodeTrue = new InNode(new ConstNode(2.0), coll);
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        InNode nodeFalse = new InNode(new ConstNode(4.0), coll);
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void testInNode_withPrimitiveArrayAndCoercion() {
        EvaluationNode coll = new ConstNode(new int[] {1, 2, 3});
        InNode nodeTrue = new InNode(new ConstNode(2.0), coll); // Double vs Int
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode byteColl = new ConstNode(new byte[] {1, 2, 3});
        InNode byteNodeTrue = new InNode(new ConstNode(2.0), byteColl);
        assertThat(byteNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode shortColl = new ConstNode(new short[] {1, 2, 3});
        InNode shortNodeTrue = new InNode(new ConstNode(2.0), shortColl);
        assertThat(shortNodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode charColl = new ConstNode(new char[] {'a', 'b', 'c'});
        InNode charNodeTrue = new InNode(new ConstNode('b'), charColl);
        assertThat(charNodeTrue.evaluate(mCtx)).isEqualTo(true);
    }

    @Test
    public void testNotInNode() {
        EvaluationNode coll = new ConstNode(new int[] {1, 2, 3});
        NotInNode nodeTrue = new NotInNode(new ConstNode(4.0), coll);
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        NotInNode nodeFalse = new NotInNode(new ConstNode(2.0), coll);
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void testContainsAnyNode() {
        EvaluationNode coll1 = new ConstNode(Set.of("a", "b"));
        EvaluationNode coll2 = new ConstNode(new String[] {"b", "c"});
        ContainsAnyNode node = new ContainsAnyNode(coll1, coll2);
        assertThat(node.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode coll3 = new ConstNode(Set.of("x", "y"));
        ContainsAnyNode node2 = new ContainsAnyNode(coll1, coll3);
        assertThat(node2.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void testContainsAllNode() {
        EvaluationNode superSet = new ConstNode(List.of(1, 2, 3, 4));
        EvaluationNode subSetTrue = new ConstNode(new int[] {2, 3});
        ContainsAllNode nodeTrue = new ContainsAllNode(superSet, subSetTrue);
        assertThat(nodeTrue.evaluate(mCtx)).isEqualTo(true);

        EvaluationNode subSetFalse = new ConstNode(new int[] {2, 5});
        ContainsAllNode nodeFalse = new ContainsAllNode(superSet, subSetFalse);
        assertThat(nodeFalse.evaluate(mCtx)).isEqualTo(false);
    }

    @Test
    public void testSizeNode() {
        SizeNode node = new SizeNode(new ConstNode(new int[] {1, 2, 3}));
        assertThat(node.evaluate(mCtx)).isEqualTo(3.0);

        SizeNode node2 = new SizeNode(new ConstNode("not_a_collection"));
        assertThat(node2.evaluate(mCtx)).isNull();
    }

    @Test
    public void testSizeNode_nullHandling() {
        SizeNode node = new SizeNode(new NullNode());
        assertThat(node.evaluate(mCtx)).isNull();
    }

    @Test
    public void testArrayReductionNode() {
        EvaluationNode coll = new ConstNode(List.of(1.0, 5.0, 3.0));

        ArrayReductionNode maxNode = new ArrayReductionNode(ArrayReductionNode.OP_MAX, coll);
        assertThat(maxNode.evaluate(mCtx)).isEqualTo(5.0);

        ArrayReductionNode minNode = new ArrayReductionNode(ArrayReductionNode.OP_MIN, coll);
        assertThat(minNode.evaluate(mCtx)).isEqualTo(1.0);

        ArrayReductionNode sumNode = new ArrayReductionNode(ArrayReductionNode.OP_SUM, coll);
        assertThat(sumNode.evaluate(mCtx)).isEqualTo(9.0);
    }

    @Test
    public void testArrayReductionNode_emptyCollection() {
        EvaluationNode coll = new ConstNode(List.of());

        ArrayReductionNode maxNode = new ArrayReductionNode(ArrayReductionNode.OP_MAX, coll);
        assertThat(maxNode.evaluate(mCtx)).isNull();

        ArrayReductionNode sumNode = new ArrayReductionNode(ArrayReductionNode.OP_SUM, coll);
        assertThat(sumNode.evaluate(mCtx)).isNull();
    }

    @Test
    public void testArrayReductionNode_mixedAndNonNumericData() {
        EvaluationNode mixedColl = new ConstNode(List.of(1.0, "ignore_me", 2.0));
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_SUM, mixedColl).evaluate(mCtx))
                .isEqualTo(3.0);
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_MAX, mixedColl).evaluate(mCtx))
                .isEqualTo(2.0);
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_MIN, mixedColl).evaluate(mCtx))
                .isEqualTo(1.0);

        EvaluationNode nonNumericColl = new ConstNode(List.of("a", "b", "c"));
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_SUM, nonNumericColl).evaluate(mCtx))
                .isNull();
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_MAX, nonNumericColl).evaluate(mCtx))
                .isNull();
        assertThat(new ArrayReductionNode(ArrayReductionNode.OP_MIN, nonNumericColl).evaluate(mCtx))
                .isNull();
    }

    @Test
    public void testNullPropagation() {
        EvaluationNode nullNode = new NullNode();
        EvaluationNode validScalar = new ConstNode(1.0);
        EvaluationNode validColl = new ConstNode(List.of(1.0, 2.0));

        assertThat(new InNode(nullNode, validColl).evaluate(mCtx)).isNull();
        assertThat(new InNode(validScalar, nullNode).evaluate(mCtx)).isNull();

        assertThat(new NotInNode(nullNode, validColl).evaluate(mCtx)).isNull();
        assertThat(new NotInNode(validScalar, nullNode).evaluate(mCtx)).isNull();

        assertThat(new ContainsAnyNode(nullNode, validColl).evaluate(mCtx)).isNull();
        assertThat(new ContainsAnyNode(validColl, nullNode).evaluate(mCtx)).isNull();

        assertThat(new ContainsAllNode(nullNode, validColl).evaluate(mCtx)).isNull();
        assertThat(new ContainsAllNode(validColl, nullNode).evaluate(mCtx)).isNull();
    }

    @Test
    public void testEmptyCollectionBehaviors() {
        EvaluationNode emptyColl = new ConstNode(List.of());
        EvaluationNode nonEmptyColl = new ConstNode(List.of(1.0, 2.0));
        EvaluationNode scalar = new ConstNode(1.0);

        assertThat(new ContainsAllNode(nonEmptyColl, emptyColl).evaluate(mCtx)).isEqualTo(true);
        assertThat(new ContainsAllNode(new ConstNode(5), new ConstNode(10)).evaluate(mCtx))
                .isNull();
        assertThat(new InNode(scalar, emptyColl).evaluate(mCtx)).isEqualTo(false);
        assertThat(new ContainsAnyNode(nonEmptyColl, emptyColl).evaluate(mCtx)).isEqualTo(false);
    }
}
