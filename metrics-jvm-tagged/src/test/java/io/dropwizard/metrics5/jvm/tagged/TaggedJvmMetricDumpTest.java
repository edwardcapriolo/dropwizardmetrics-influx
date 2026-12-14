package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Comparator;

class TaggedJvmMetricDumpTest {
    @Test
    void dumpRegisteredMetricNames() {
        Assumptions.assumeTrue(Boolean.getBoolean("dumpTaggedJvmMetrics"),
                "Set -DdumpTaggedJvmMetrics=true to dump tagged JVM metrics");

        MetricRegistry registry = new MetricRegistry();
        registry.registerAll(MetricName.build("jvm.memory"), new MemoryUsageGaugeSet());
        registry.registerAll(MetricName.build("jvm.gc"), new GarbageCollectorMetricSet());
        registry.registerAll(MetricName.build("jvm.threads"), new ThreadStatesGaugeSet());
        registry.registerAll(MetricName.build("jvm.buffers"),
                new BufferPoolMetricSet(ManagementFactory.getPlatformMBeanServer()));
        registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());

        registry.getMetrics().keySet().stream()
                .sorted(Comparator.comparing(MetricName::toString))
                .forEach(name -> System.out.println(name.getKey() + " tags=" + name.getTags()));
    }
}
