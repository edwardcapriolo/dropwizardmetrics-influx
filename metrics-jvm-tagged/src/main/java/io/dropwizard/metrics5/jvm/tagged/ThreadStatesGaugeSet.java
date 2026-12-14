package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Metric;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricSet;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Thread metrics with thread state represented as a tag. */
public class ThreadStatesGaugeSet implements MetricSet {
    private static final int STACK_TRACE_DEPTH = 0;

    private final ThreadMXBean threads;

    public ThreadStatesGaugeSet() {
        this(ManagementFactory.getThreadMXBean());
    }

    public ThreadStatesGaugeSet(ThreadMXBean threads) {
        this.threads = threads;
    }

    @Override
    public Map<MetricName, Metric> getMetrics() {
        Map<MetricName, Metric> metrics = new HashMap<>();
        for (Thread.State state : Thread.State.values()) {
            metrics.put(TaggedNames.state(state.toString().toLowerCase()),
                    (Gauge<Integer>) () -> getThreadCount(state));
        }
        metrics.put(TaggedNames.statistic("count"), (Gauge<Integer>) threads::getThreadCount);
        metrics.put(TaggedNames.statistic("daemon-count"), (Gauge<Integer>) threads::getDaemonThreadCount);
        metrics.put(TaggedNames.statistic("peak-count"), (Gauge<Integer>) threads::getPeakThreadCount);
        metrics.put(TaggedNames.statistic("total-started"),
                (Gauge<Long>) threads::getTotalStartedThreadCount);
        return Collections.unmodifiableMap(metrics);
    }

    private int getThreadCount(Thread.State state) {
        int count = 0;
        ThreadInfo[] allThreads = threads.getThreadInfo(threads.getAllThreadIds(), STACK_TRACE_DEPTH);
        for (ThreadInfo info : allThreads) {
            if (info != null && info.getThreadState() == state) {
                count++;
            }
        }
        return count;
    }
}
