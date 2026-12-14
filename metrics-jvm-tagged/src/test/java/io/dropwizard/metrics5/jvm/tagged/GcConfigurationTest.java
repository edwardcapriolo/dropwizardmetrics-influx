package io.dropwizard.metrics5.jvm.tagged;

import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GcConfigurationTest {
    @Test
    void discoversGcAndMemoryPoolMetricsForTheSelectedCollector() {
        assertFalse(new GarbageCollectorMetricSet().getMetrics().isEmpty());
        assertFalse(new MemoryUsageGaugeSet().getMetrics().isEmpty());
        assertFalse(ManagementFactory.getMemoryPoolMXBeans().isEmpty());

        assertTrue(new GarbageCollectorMetricSet().getMetrics().keySet().stream()
                .allMatch(name -> name.getTags().containsKey("collector")));
    }
}
