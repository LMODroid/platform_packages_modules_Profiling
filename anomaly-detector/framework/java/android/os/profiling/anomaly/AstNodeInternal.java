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

import android.annotation.Hide;
import android.os.PersistableBundle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Internal representation of a node in the Abstract Syntax Tree (AST) for the flexible rule engine.
 */
@Hide
public class AstNodeInternal {
    @Hide public static final int MAX_AST_TREE_DEPTH = 100;

    private final String mNodeType;
    private final List<AstNodeInternal> mChildren;
    private final PersistableBundle mParams;

    public AstNodeInternal(
            String nodeType, List<AstNodeInternal> children, PersistableBundle params) {
        mNodeType = Objects.requireNonNull(nodeType);
        mChildren = children != null ? new ArrayList<>(children) : new ArrayList<>();
        mParams = params != null ? new PersistableBundle(params) : new PersistableBundle();
    }

    public String getNodeType() {
        return mNodeType;
    }

    public List<AstNodeInternal> getChildrenInternal() {
        return Collections.unmodifiableList(mChildren);
    }

    public PersistableBundle getParams() {
        return new PersistableBundle(mParams);
    }

    /*
     * "deprecation" suppression: PersistableBundle.get(String) is deprecated, but used here for
     * generic key-value comparison across different types.
     * "EqualsGetClass" suppression: The API class AstNode (which extends AstNodeInternal)
     * is final and adds no state, but semantically, we want to maintain a strict type equality to
     * distinguish internal objects from API objects.
     */
    @Override
    @SuppressWarnings({"deprecation", "EqualsGetClass"})
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AstNodeInternal that = (AstNodeInternal) o;
        if (!Objects.equals(mNodeType, that.mNodeType)) return false;
        if (!Objects.equals(mChildren, that.mChildren)) return false;

        if (mParams.size() != that.mParams.size()) {
            return false;
        }
        for (String key : mParams.keySet()) {
            if (!that.mParams.containsKey(key)) {
                return false;
            }
            if (!Objects.deepEquals(mParams.get(key), that.mParams.get(key))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(mNodeType, mChildren);
        int bundleHash = 0;
        for (String key : mParams.keySet()) {
            Object value = mParams.get(key);
            bundleHash += Objects.hash(key, Arrays.deepHashCode(new Object[] {value}));
        }
        result = 31 * result + bundleHash;
        return result;
    }
}
