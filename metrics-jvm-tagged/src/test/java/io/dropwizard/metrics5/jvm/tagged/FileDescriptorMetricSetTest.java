package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileDescriptorMetricSetTest {
    @Test
    void registersAStableTaggedMetricOnUnix() {
        assumeTrue(ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.UnixOperatingSystemMXBean);

        MetricRegistry registry = new MetricRegistry();
        registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());

        assertTrue(registry.getMetrics().keySet().stream().anyMatch(name ->
                assertFileDescriptorName(name)));
    }

    private boolean assertFileDescriptorName(MetricName name) {
        assertEquals("jvm.fd", name.getKey());
        assertEquals("usage", name.getTags().get("statistic"));
        return true;
    }
}
