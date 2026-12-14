package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Comparator;
import java.util.Map;

class TaggedJvmConsoleTest {
    @Test
    void reportTaggedJvmValuesEverySecond() throws InterruptedException {
        Assumptions.assumeTrue(Boolean.getBoolean("consoleTaggedJvmMetrics"),
                "Set -DconsoleTaggedJvmMetrics=true to print tagged JVM values");

        int seconds = Integer.getInteger("consoleTaggedJvmMetrics.seconds", 10);
        MetricRegistry registry = new MetricRegistry();
        registry.registerAll(MetricName.build("jvm.memory"), new MemoryUsageGaugeSet());
        registry.registerAll(MetricName.build("jvm.gc"), new GarbageCollectorMetricSet());
        registry.registerAll(MetricName.build("jvm.threads"), new ThreadStatesGaugeSet());
        registry.registerAll(MetricName.build("jvm.buffers"),
                new BufferPoolMetricSet(ManagementFactory.getPlatformMBeanServer()));
        registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());

        for (int second = 1; second <= seconds; second++) {
            System.out.println("--- tagged JVM metrics: second " + second + " ---");
            registry.getMetrics().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(Comparator.comparing(MetricName::toString)))
                    .forEach(entry -> print(entry.getKey(), entry.getValue()));
            if (second < seconds) {
                Thread.sleep(1000L);
            }
        }
    }

    @SuppressWarnings("rawtypes")
    private void print(MetricName name, Metric metric) {
        if (metric instanceof Gauge gauge) {
            System.out.println(name.getKey() + " tags=" + name.getTags() + " value=" + gauge.getValue());
        }
    }
}
