package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.MetricSet;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaggedJvmMetricSetTest {
    @Test
    void memoryPoolDimensionsAreTags() {
        Map<MetricName, Metric> metrics = new MemoryUsageGaugeSet().getMetrics();

        assertFalse(metrics.isEmpty());
        assertTrue(metrics.keySet().stream().anyMatch(name ->
                name.getTags().containsKey("pool") && name.getTags().containsKey("statistic")));
        assertTrue(metrics.keySet().stream().noneMatch(name -> name.getKey().contains("pools.")));
    }

    @Test
    void garbageCollectorDimensionsAreTags() {
        Map<MetricName, Metric> metrics = new GarbageCollectorMetricSet().getMetrics();

        assertFalse(metrics.isEmpty());
        assertTrue(metrics.keySet().stream().allMatch(name ->
                name.getTags().containsKey("collector")
                        && name.getTags().containsKey("statistic")));
        assertTrue(metrics.keySet().stream().noneMatch(name -> name.getKey().contains("Generation")));
    }

    @Test
    void metricSetCanBeRegisteredUnderStableMeasurement() {
        MetricRegistry registry = new MetricRegistry();
        registry.registerAll(MetricName.build("jvm.memory"), new MemoryUsageGaugeSet());

        assertTrue(registry.getMetrics().keySet().stream().anyMatch(name ->
                "jvm.memory".equals(name.getKey())
                        && "heap".equals(name.getTags().get("area"))));
    }
}
