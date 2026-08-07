package io.teknek.metricsinflux.spark;

import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public class SparkMetricMeasurementTransformer implements MetricMeasurementTransformer {
    public static final String TAG_APPLICATION = "application";
    public static final String TAG_ROLE = "role";
    public static final String TAG_EXECUTOR_ID = "executor_id";
    public static final String ROLE_DRIVER = "driver";
    public static final String ROLE_EXECUTOR = "executor";

    private final String application;
    private final boolean includeExecutorId;

    public SparkMetricMeasurementTransformer(String application, boolean includeExecutorId) {
        this.application = application;
        this.includeExecutorId = includeExecutorId;
    }

    @Override
    public Map<String, String> tags(String metricName) {
        Map<String, String> tags = new HashMap<>();
        if (application != null && !application.isBlank()) {
            tags.put(TAG_APPLICATION, application);
        }

        String[] parts = metricName.split("\\.");
        if (parts.length < 3) {
            return tags;
        }

        String instance = parts[1];
        if (ROLE_DRIVER.equals(instance)) {
            tags.put(TAG_ROLE, ROLE_DRIVER);
        } else {
            tags.put(TAG_ROLE, ROLE_EXECUTOR);
            if (includeExecutorId) {
                tags.put(TAG_EXECUTOR_ID, instance);
            }
        }
        return tags;
    }

    @Override
    public String measurementName(String metricName) {
        String[] parts = metricName.split("\\.");
        if (parts.length < 3) {
            return metricName;
        }
        return String.join(".", Arrays.copyOfRange(parts, 2, parts.length));
    }
}
