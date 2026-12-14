package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Buffer-pool metrics with the pool and statistic dimensions represented as tags. */
public class BufferPoolMetricSet implements MetricSet {
    private static final Logger LOGGER = LoggerFactory.getLogger(BufferPoolMetricSet.class);
    private static final String[] ATTRIBUTES = {"Count", "MemoryUsed", "TotalCapacity"};
    private static final String[] STATISTICS = {"count", "used", "capacity"};
    private static final String[] POOLS = {"direct", "mapped"};

    private final MBeanServer server;

    public BufferPoolMetricSet(MBeanServer server) {
        this.server = server;
    }

    @Override
    public Map<MetricName, Metric> getMetrics() {
        Map<MetricName, Metric> metrics = new HashMap<>();
        for (String pool : POOLS) {
            for (int i = 0; i < ATTRIBUTES.length; i++) {
                try {
                    ObjectName objectName = new ObjectName("java.nio:type=BufferPool,name=" + pool);
                    server.getMBeanInfo(objectName);
                    metrics.put(TaggedNames.pool(pool, STATISTICS[i]),
                            new JmxAttributeGauge(server, objectName, ATTRIBUTES[i]));
                } catch (JMException ignored) {
                    LOGGER.debug("Unable to load buffer pool MBean for {}", pool);
                }
            }
        }
        return Collections.unmodifiableMap(metrics);
    }
}
