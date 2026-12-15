package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileDescriptorMetricSetTest {
    @Test
    void registersAStableTaggedMetricOnUnix() {
        assumeTrue(ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.UnixOperatingSystemMXBean);

        MetricRegistry registry = new MetricRegistry();
        registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());

        assertTrue(hasMetric(registry, "jvm.fd", "used"));
        assertTrue(hasMetric(registry, "jvm.fd", "total"));
        assertTrue(hasMetric(registry, "jvm.fd.usage", "usage"));
    }

    private boolean hasMetric(MetricRegistry registry, String measurement, String statistic) {
        return registry.getMetrics().keySet().stream().anyMatch(name ->
                measurement.equals(name.getKey())
                        && statistic.equals(name.getTags().get("statistic")));
    }
}
