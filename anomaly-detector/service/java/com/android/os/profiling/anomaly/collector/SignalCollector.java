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

package com.android.os.profiling.anomaly.collector;

import static android.annotation.SystemApi.Client.SYSTEM_SERVER;

import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.SystemApi;
import android.os.Bundle;
import android.os.OutcomeReceiver;
import android.os.profiling.anomaly.flags.Flags;

/**
 * Defines the contract for a data collector provided by the platform. The platform will implement
 * this interface, and the anomaly detector will use it to subscribe to data streams, request
 * current data snapshots, and trigger immediate updates.
 *
 * @param <T> The specific type of {@link SignalCollectorConfig} this collector understands.
 * @param <U> The specific type of {@link SignalCollectorData} this collector produces.
 */
@SystemApi(client = SYSTEM_SERVER)
@FlaggedApi(Flags.FLAG_ANOMALY_DETECTOR_CORE_C)
public interface SignalCollector<T extends SignalCollectorConfig, U extends SignalCollectorData> {

    /**
     * Subscribes the anomaly detector to a stream of data based on the provided configuration. The
     * platform will start collecting data according to the {@code config} and deliver updates
     * asynchronously via the {@code listener}.
     *
     * <p>This method should be used for push mode (active mode) subscriptions where the collector
     * actively pushes data updates to the listener.
     *
     * <p>Implementations must ensure that this method is thread-safe.
     *
     * @param config The specific configuration for the data stream.
     * @param listener The callback to receive data updates or errors.
     * @return A {@link SubscriptionId} representing the unique handle for this subscription. This
     *     ID can be used later to unsubscribe or request updates.
     * @throws IllegalArgumentException if the configuration is invalid or unsupported.
     */
    @NonNull
    SubscriptionId subscribe(@NonNull T config, @NonNull OutcomeReceiver<U, Throwable> listener);

    /**
     * Subscribes to the collector in pull-only (polling) mode based on the provided configuration.
     * No asynchronous data will be pushed.
     *
     * @param config The specific configuration.
     * @return A {@link SubscriptionId} representing the unique handle for this subscription.
     * @throws IllegalArgumentException if the configuration is invalid or unsupported.
     * @throws UnsupportedOperationException if pull-only subscription is not supported by this
     *     collector.
     */
    @FlaggedApi(android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    @NonNull
    default SubscriptionId subscribe(@NonNull T config) {
        throw new UnsupportedOperationException("Pull-only subscription not supported");
    }

    /**
     * Unsubscribes from a previously established data stream using its handle. Once unsubscribed,
     * no further data will be delivered for this handle.
     *
     * <p>Implementations must ensure that this method is thread-safe.
     *
     * @param subscriptionId The {@link SubscriptionId} of the subscription to cancel.
     * @throws IllegalArgumentException if the handle is invalid or not found.
     */
    void unsubscribe(@NonNull SubscriptionId subscriptionId);

    /**
     * Retrieves the current, instantaneous value of the data associated with the context identified
     * by the given {@code subscriptionId}.
     *
     * <p>This call is synchronous and provides the latest available data snapshot that this
     * specific collector type produces for the given subscription context. It may bypass the
     * original subscription's asynchronous delivery model or specific configuration constraints for
     * this immediate request.
     *
     * @param subscriptionId The {@link SubscriptionId} identifying the context for which to
     *     retrieve the current data.
     * @return The current data snapshot (U). Returns {@code null} if no data is currently available
     *     for the specified context.
     * @throws IllegalArgumentException if the {@code subscriptionId} is not recognized or invalid.
     */
    @Nullable
    U getData(@NonNull SubscriptionId subscriptionId);

    /**
     * Retrieves the current, instantaneous value of the data associated with the context identified
     * by the given {@code subscriptionId} and filtered by {@code queryParams}.
     *
     * <p>The collector applies the query parameters it supports and ignores any unrecognized or
     * unsupported keys in {@code queryParams}.
     *
     * <p>The parameters that were successfully applied (filtered or aggregated by) must be
     * represented directly in the returned {@link FlexibleData}'s payload bundle. The value
     * returned for these keys does not need to be an exact echo of the requested parameter; rather,
     * it must represent the <b>actually applied or observed value</b> resulting from the operation.
     *
     * <p>For example:
     *
     * <ul>
     *   <li>If the query requests a filter {@code uid = 1000}, and the collector filters by it, it
     *       returns {@code uid = 1000} in the payload.
     *   <li>If the query requests an aggregation window {@code bucket_sec = 5}, but the collector
     *       degrades this to a supported {@code 10} seconds, it must return {@code bucket_sec = 10}
     *       in the payload to indicate the actual window used.
     *   <li>If the query requests a threshold filter (e.g., {@code min_sdk = 30}), the collector
     *       satisfies the contract by returning the specific observed value that matched the
     *       filter, e.g., {@code sdk_version = 34}.
     * </ul>
     *
     * <p>If the collector does not support query parameters, it can ignore them. The default
     * implementation falls back to {@link #getData(SubscriptionId)}.
     *
     * @param subscriptionId The {@link SubscriptionId} identifying the context.
     * @param queryParams Parameters to filter/scope the request, or null/empty.
     * @return The current data snapshot, or null if not available.
     */
    @FlaggedApi(android.os.profiling.anomaly.beta.flags.Flags.FLAG_ANOMALY_DETECTOR_RULE_ENGINE)
    @Nullable
    default U getData(@NonNull SubscriptionId subscriptionId, @Nullable Bundle queryParams) {
        return getData(subscriptionId);
    }

    /**
     * Forces an immediate data collection and delivery for a specific active subscription. The
     * collected data will be delivered asynchronously via the {@link OutcomeReceiver} originally
     * provided during the {@link #subscribe(SignalCollectorConfig, OutcomeReceiver)} call for the
     * given handle. This can be used to request an immediate update, independent of any interval or
     * trigger.
     *
     * @param subscriptionId The {@link SubscriptionId} of the active subscription for which to
     *     request an update.
     * @throws IllegalArgumentException if the provided handle is invalid or does not correspond to
     *     an active subscription.
     */
    void requestUpdate(@NonNull SubscriptionId subscriptionId);
}
