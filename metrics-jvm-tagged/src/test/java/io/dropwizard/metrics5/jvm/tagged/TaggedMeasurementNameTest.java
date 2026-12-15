package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TaggedMeasurementNameTest {
    @Test
    void ratioMetricsUseSeparateMeasurements() {
        MetricName memoryUsage = TaggedNames.measurement("usage", "area", "heap", "statistic", "usage");
        MetricName fileDescriptorUsage = TaggedNames.measurement("usage", "statistic", "usage");

        assertEquals("usage", memoryUsage.getKey());
        assertEquals("usage", fileDescriptorUsage.getKey());
    }
}
