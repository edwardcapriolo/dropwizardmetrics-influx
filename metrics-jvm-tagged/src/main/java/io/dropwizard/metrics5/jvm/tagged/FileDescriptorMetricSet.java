package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricSet;

import java.lang.management.OperatingSystemMXBean;
import java.util.HashMap;
import java.util.Map;

/** File-descriptor metrics registered under one stable measurement name. */
public class FileDescriptorMetricSet implements MetricSet {
    private final FileDescriptorRatioGauge gauge;
    private final OperatingSystemMXBean operatingSystem;

    public FileDescriptorMetricSet() {
        this(java.lang.management.ManagementFactory.getOperatingSystemMXBean());
    }

    public FileDescriptorMetricSet(OperatingSystemMXBean operatingSystem) {
        this.operatingSystem = operatingSystem;
        this.gauge = new FileDescriptorRatioGauge(operatingSystem);
    }

    @Override
    public Map<MetricName, Metric> getMetrics() {
        Map<MetricName, Metric> metrics = new HashMap<>();
        metrics.put(TaggedNames.measurement("usage", "statistic", "usage"), gauge);
        metrics.put(TaggedNames.statistic("used"), (io.dropwizard.metrics5.Gauge<Double>) () -> (double) used());
        metrics.put(TaggedNames.statistic("total"), (io.dropwizard.metrics5.Gauge<Double>) () -> (double) total());
        return Map.copyOf(metrics);
    }

    private long used() {
        if (operatingSystem instanceof com.sun.management.UnixOperatingSystemMXBean unix) {
            return unix.getOpenFileDescriptorCount();
        }
        return -1L;
    }

    private long total() {
        if (operatingSystem instanceof com.sun.management.UnixOperatingSystemMXBean unix) {
            return unix.getMaxFileDescriptorCount();
        }
        return -1L;
    }
}
