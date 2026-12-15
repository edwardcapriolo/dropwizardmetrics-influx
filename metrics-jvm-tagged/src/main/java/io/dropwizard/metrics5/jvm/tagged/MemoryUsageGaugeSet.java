package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricSet;
import io.dropwizard.metrics5.RatioGauge;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** JVM memory metrics with memory area and pool dimensions represented as tags. */
public class MemoryUsageGaugeSet implements MetricSet {
    private final MemoryMXBean memory;
    private final List<MemoryPoolMXBean> pools;

    public MemoryUsageGaugeSet() {
        this(ManagementFactory.getMemoryMXBean(), ManagementFactory.getMemoryPoolMXBeans());
    }

    public MemoryUsageGaugeSet(MemoryMXBean memory, Collection<MemoryPoolMXBean> pools) {
        this.memory = memory;
        this.pools = new ArrayList<>(pools);
    }

    @Override
    public Map<MetricName, Metric> getMetrics() {
        Map<MetricName, Metric> metrics = new HashMap<>();
        addTotalUsage(metrics);
        addUsage(metrics, "heap", memory::getHeapMemoryUsage);
        addUsage(metrics, "non-heap", memory::getNonHeapMemoryUsage);

        for (MemoryPoolMXBean pool : pools) {
            String name = pool.getName();
            addGauge(metrics, TaggedNames.pool(name, "init"), () -> (double) pool.getUsage().getInit());
            addGauge(metrics, TaggedNames.pool(name, "used"), () -> (double) pool.getUsage().getUsed());
            addGauge(metrics, TaggedNames.pool(name, "max"), () -> (double) pool.getUsage().getMax());
            addGauge(metrics, TaggedNames.pool(name, "committed"), () -> (double) pool.getUsage().getCommitted());
            addRatio(metrics, TaggedNames.measurement("usage", "pool", name, "statistic", "usage"),
                    () -> pool.getUsage());
            if (pool.getCollectionUsage() != null) {
                addGauge(metrics, TaggedNames.pool(name, "used-after-gc"),
                        () -> (double) pool.getCollectionUsage().getUsed());
            }
        }
        return Collections.unmodifiableMap(metrics);
    }

    private void addTotalUsage(Map<MetricName, Metric> metrics) {
        addGauge(metrics, TaggedNames.area("total", "init"), () -> (double)
                (memory.getHeapMemoryUsage().getInit() + memory.getNonHeapMemoryUsage().getInit()));
        addGauge(metrics, TaggedNames.area("total", "used"), () -> (double)
                (memory.getHeapMemoryUsage().getUsed() + memory.getNonHeapMemoryUsage().getUsed()));
        addGauge(metrics, TaggedNames.area("total", "committed"), () -> (double)
                (memory.getHeapMemoryUsage().getCommitted() + memory.getNonHeapMemoryUsage().getCommitted()));
        addGauge(metrics, TaggedNames.area("total", "max"), () -> {
            long nonHeapMax = memory.getNonHeapMemoryUsage().getMax();
            return (double) (nonHeapMax == -1 ? -1 : memory.getHeapMemoryUsage().getMax() + nonHeapMax);
        });
    }

    private void addUsage(Map<MetricName, Metric> metrics, String area,
                          java.util.function.Supplier<MemoryUsage> usageSupplier) {
        addGauge(metrics, TaggedNames.area(area, "init"), () -> (double) usageSupplier.get().getInit());
        addGauge(metrics, TaggedNames.area(area, "used"), () -> (double) usageSupplier.get().getUsed());
        addGauge(metrics, TaggedNames.area(area, "max"), () -> (double) usageSupplier.get().getMax());
        addGauge(metrics, TaggedNames.area(area, "committed"), () -> (double) usageSupplier.get().getCommitted());
        addRatio(metrics, TaggedNames.measurement("usage", "area", area, "statistic", "usage"),
                usageSupplier);
    }

    private void addGauge(Map<MetricName, Metric> metrics, MetricName name, Gauge<Double> gauge) {
        metrics.put(name, gauge);
    }

    private void addRatio(Map<MetricName, Metric> metrics, MetricName name,
                          java.util.function.Supplier<MemoryUsage> usageSupplier) {
        metrics.put(name, new RatioGauge() {
            @Override
            protected Ratio getRatio() {
                MemoryUsage usage = usageSupplier.get();
                long denominator = usage.getMax() == -1 ? usage.getCommitted() : usage.getMax();
                return Ratio.of(usage.getUsed(), denominator);
            }
        });
    }
}
