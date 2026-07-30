/*
 * Copyright (C) 2025 The Android Open Source Project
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

import android.os.Bundle;

import android.os.profiling.anomaly.AstNodeParcel;
import android.os.PersistableBundle;
import android.os.profiling.anomaly.RuleDataSourceParcel;
import android.os.profiling.anomaly.RuleEnablementParcel;

/**
 * Parcelable to represent a {@link android.os.profiling.anomaly.Rule} for the anomaly detector.
 *
 * @hide
 */
parcelable RuleParcel {
   /**
    * The name of the rule.
    * {@see android.os.profiling.anomaly.Rule#mName}
    */
   String name;

   /**
    * The unique 64-bit ID of the rule. Mandatory for flexible rules.
    */
   long ruleId;

   /**
    * The actions to take when the anomaly condition is met.
    * {@see android.os.profiling.anomaly.Rule#mAnomalyActions}
    */
   int[] anomalyActions;

   /**
    * The type of condition that this rule contains.
    * {@see android.os.profiling.anomaly.Rule#mConditionType}
    */
   String conditionType;

   /**
    * A Bundle containing the specific parameters for the rule condition.
    * The contents of this Bundle depend on the {@code conditionType}.
    * {@see android.os.profiling.anomaly.Rule#mRuleCondition}.
    */
   @nullable Bundle ruleCondition;

   /**
    * The required data sources for flexible rules.
    */
   @nullable List<RuleDataSourceParcel> dataSources;

   /**
    * The AST root node for flexible rules.
    */
   @nullable AstNodeParcel conditionTree;

   /**
    * Configuration for dynamic reporting for flexible rules.
    */
   @nullable PersistableBundle reportConfig;

   /**
    * Rules to enable when this rule triggers.
    */
   @nullable List<RuleEnablementParcel> rulesToEnable;

   /**
    * Rules to disable when this rule triggers.
    * This array contains the 64-bit unique IDs of the rules to disable.
    */
   @nullable long[] rulesToDisable;
}
