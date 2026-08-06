/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.os.profiling;

import android.util.ArrayMap;
import android.util.SparseArray;

/**
 * This is a copy/paste of {@link com.android.internal.app.ProcessMap} with change:
 *
 * <ul>
 *   <li>remove does not return the removed object which leveraged a hidden SparseArray API.
 * </ul>
 */
public class ProcessMap<E> {
    final ArrayMap<String, SparseArray<E>> mMap = new ArrayMap<String, SparseArray<E>>();

    public E get(String name, int uid) {
        SparseArray<E> uids = mMap.get(name);
        if (uids == null) return null;
        return uids.get(uid);
    }

    public void put(String name, int uid, E value) {
        SparseArray<E> uids = mMap.get(name);
        if (uids == null) {
            uids = new SparseArray<E>(1);
            mMap.put(name, uids);
        }
        uids.put(uid, value);
    }

    /**
     * Remove the entry for the given name and uid.
     *
     * @return true if an entry was removed, false otherwise.
     */
    public boolean remove(String name, int uid) {
        SparseArray<E> uids = mMap.get(name);
        if (uids != null) {
            int indexOfUid = uids.indexOfKey(uid);
            if (indexOfUid >= 0) {
                uids.removeAt(indexOfUid);
                if (uids.size() == 0) {
                    mMap.remove(name);
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Remove all entries for the given process name.
     *
     * @return true if entries were removed, false otherwise.
     */
    public boolean remove(String name) {
        return mMap.remove(name) != null;
    }

    /**
     * Remove all entries for the given UID across all process names.
     *
     * @return true if any entry was removed, false otherwise.
     */
    public boolean removeUid(int uid) {
        boolean removed = false;
        for (int i = mMap.size() - 1; i >= 0; i--) {
            SparseArray<E> uidTriggersMap = mMap.valueAt(i);
            if (uidTriggersMap != null) {
                int indexOfUid = uidTriggersMap.indexOfKey(uid);
                if (indexOfUid >= 0) {
                    uidTriggersMap.removeAt(indexOfUid);
                    removed = true;
                    if (uidTriggersMap.size() == 0) {
                        mMap.removeAt(i);
                    }
                }
            }
        }
        return removed;
    }

    /** Clears all entries from the map. */
    public void clear() {
        mMap.clear();
    }

    /** Returns whether the map is empty. */
    public boolean isEmpty() {
        return mMap.isEmpty();
    }

    public ArrayMap<String, SparseArray<E>> getMap() {
        return mMap;
    }

    public int size() {
        return mMap.size();
    }
}
