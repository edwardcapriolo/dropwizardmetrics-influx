package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricSet;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Garbage-collector metrics with the collector dimension represented as a tag. */
public class GarbageCollectorMetricSet implements MetricSet {
    private final List<GarbageCollectorMXBean> collectors;

    public GarbageCollectorMetricSet() {
        this(ManagementFactory.getGarbageCollectorMXBeans());
    }

    public GarbageCollectorMetricSet(Collection<GarbageCollectorMXBean> collectors) {
        this.collectors = new ArrayList<>(collectors);
    }

    @Override
    public Map<MetricName, Metric> getMetrics() {
        Map<MetricName, Metric> metrics = new HashMap<>();
        for (GarbageCollectorMXBean collector : collectors) {
            String name = collector.getName();
            metrics.put(TaggedNames.collector(name, "count"),
                    (Gauge<Long>) collector::getCollectionCount);
            metrics.put(TaggedNames.collector(name, "time"),
                    (Gauge<Long>) collector::getCollectionTime);
        }
        return Collections.unmodifiableMap(metrics);
    }
}
