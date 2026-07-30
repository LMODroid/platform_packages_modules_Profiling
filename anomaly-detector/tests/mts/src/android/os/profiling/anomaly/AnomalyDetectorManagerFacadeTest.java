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

package android.os.profiling.anomaly;

import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doNothing;

import android.content.Context;
import android.os.Bundle;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.util.Collections;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class AnomalyDetectorManagerFacadeTest {

    @Mock private IAnomalyDetectorService mMockService;

    private AnomalyDetectorManager mManager;

    @Before
    public void setUp() throws Exception {
        MockitoAnnotations.initMocks(this);
        Context context = ApplicationProvider.getApplicationContext();
        mManager = new AnomalyDetectorManager(context, mMockService);
        doNothing().when(mMockService).setRules(anyList());
    }

    @Test
    public void testSetAnomalyDetectorRules_flexibleRuleNested_doesNotThrow() {
        AstNode tree = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).build();
        // Create a nested tree up to the max depth
        for (int i = 0; i < AstNode.MAX_AST_TREE_DEPTH; i++) {
            tree = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).addChild(tree).build();
        }

        Rule rule =
                new Rule.Builder()
                        .setName("test_rule")
                        .setRuleId(12345L)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConditionTree(tree)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        // Should successfully convert to IPC parcels without throwing depth exception
        mManager.setAnomalyDetectorRules(Collections.singleton(rule));
    }

    @Test
    public void testSetAnomalyDetectorRules_flexibleRuleTooDeep_throwsIllegalArgumentException() {
        AstNode tree = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).build();
        // Exceed the max depth
        for (int i = 0; i < AstNode.MAX_AST_TREE_DEPTH + 1; i++) {
            tree = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).addChild(tree).build();
        }

        Rule rule =
                new Rule.Builder()
                        .setName("test_rule")
                        .setRuleId(12345L)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConditionTree(tree)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        assertThrows(
                IllegalArgumentException.class,
                () -> mManager.setAnomalyDetectorRules(Collections.singleton(rule)));
    }

    @Test
    public void testSetAnomalyDetectorRules_legacyRule_doesNotThrow() {
        Bundle bundle = new Bundle();
        bundle.putString(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_INTERFACE_NAME, "test_interface");
        bundle.putString(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_METHOD_NAME, "test_method");
        bundle.putInt(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_CALL_LIMIT, 10);
        bundle.putLong(Rule.BUNDLE_KEY_CONDITION_BINDER_SPAM_BINDER_CALL_INTERVAL_MILLIS, 1000L);

        Rule rule =
                new Rule.Builder()
                        .setName("legacy_rule")
                        .setConditionType(Rule.CONDITION_TYPE_BINDER_SPAM)
                        .setRuleCondition(bundle)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        // Should successfully convert to IPC parcels without throwing exception
        mManager.setAnomalyDetectorRules(Collections.singleton(rule));
    }
}
