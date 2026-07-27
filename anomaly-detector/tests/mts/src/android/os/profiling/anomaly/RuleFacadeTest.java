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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.Duration;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class RuleFacadeTest {

    @Test
    public void testRuleBuilderAndGetters() {
        AstNode tree = new AstNode.Builder(AstNode.NODE_TYPE_UNKNOWN).build();
        RuleDataSource ds = new RuleDataSource.Builder("alias", "collector").build();
        RuleEnablement enablement = new RuleEnablement(12345L, Duration.ofMinutes(1));

        Rule rule =
                new Rule.Builder()
                        .setName("flex_rule")
                        .setRuleId(111L)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConditionTree(tree)
                        .addDataSource(ds)
                        .setReportParameter("template", "test")
                        .addRuleToEnable(enablement)
                        .addRuleToDisable(5555L)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        assertNotNull(rule);
        assertEquals(Rule.CONDITION_TYPE_FLEXIBLE_RULE, rule.getConditionType());
        assertEquals(AstNode.NODE_TYPE_UNKNOWN, rule.getConditionTree().getNodeType());
        assertEquals(
                AstNode.NODE_TYPE_UNKNOWN,
                rule.getConditionTree().getNodeType()); // Call twice to hit the cache
        assertEquals(1, rule.getDataSources().size());
        assertEquals(1, rule.getDataSources().size()); // Call twice to hit the cache
        assertEquals("alias", rule.getDataSources().iterator().next().getAlias());
        assertEquals("test", rule.getReportParameterString("template"));
        assertEquals(1, rule.getRulesToEnable().size());
        assertEquals(1, rule.getRulesToEnable().size()); // Call twice to hit the cache
        assertEquals(12345L, rule.getRulesToEnable().iterator().next().getRuleId());
        assertEquals(60000L, rule.getRulesToEnable().iterator().next().getTtl().toMillis());
        assertEquals(1, rule.getRulesToDisable().length);
        assertEquals(5555L, rule.getRulesToDisable()[0]);
    }

    @Test
    public void testRuleBuilder_missingTreeForFlexibleRule_throws() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new Rule.Builder()
                                .setName("flex_rule")
                                .setRuleId(111L)
                                .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                                .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                                .build());
    }

    @Test
    public void testRule_parceling() {
        AstNode tree = new AstNode.Builder(AstNode.NODE_TYPE_CONST).build();
        RuleDataSource ds = new RuleDataSource.Builder("alias", "collector").build();
        RuleEnablement enablement = new RuleEnablement(12345L, java.time.Duration.ofMinutes(1));

        android.os.PersistableBundle config = new android.os.PersistableBundle();
        config.putString("template", "test");

        Rule original =
                new Rule.Builder()
                        .setName("flex_rule")
                        .setRuleId(111L)
                        .setConditionType(Rule.CONDITION_TYPE_FLEXIBLE_RULE)
                        .setConditionTree(tree)
                        .addDataSource(ds)
                        .setReportParameter("template", "test")
                        .addRuleToEnable(enablement)
                        .addRuleToDisable(5555L)
                        .addAnomalyAction(Rule.ACTION_TYPE_LOG)
                        .build();

        android.os.Parcel parcel = android.os.Parcel.obtain();
        original.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Rule createdFromParcel = Rule.CREATOR.createFromParcel(parcel);

        assertEquals(original.getName(), createdFromParcel.getName());
        assertEquals(original.getRuleId(), createdFromParcel.getRuleId());
        assertEquals(original.getConditionType(), createdFromParcel.getConditionType());
        assertEquals(original.getAnomalyActions(), createdFromParcel.getAnomalyActions());
        assertEquals(
                original.getRulesToDisable().length, createdFromParcel.getRulesToDisable().length);
        assertEquals(original.getRulesToDisable()[0], createdFromParcel.getRulesToDisable()[0]);
        assertEquals(
                original.getRulesToEnable().iterator().next().getRuleId(),
                createdFromParcel.getRulesToEnable().iterator().next().getRuleId());
        assertEquals(original.getDataSources().size(), createdFromParcel.getDataSources().size());
        assertEquals(
                original.getReportParameterString("template"),
                createdFromParcel.getReportParameterString("template"));

        parcel.recycle();
    }
}
