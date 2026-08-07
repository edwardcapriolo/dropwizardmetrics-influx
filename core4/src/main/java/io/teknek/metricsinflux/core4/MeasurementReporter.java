package io.teknek.metricsinflux.core4;

import com.codahale.metrics.Clock;
import com.codahale.metrics.Counter;
import com.codahale.metrics.Gauge;
import com.codahale.metrics.Histogram;
import com.codahale.metrics.Meter;
import com.codahale.metrics.MetricFilter;
import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.ScheduledReporter;
import com.codahale.metrics.Snapshot;
import com.codahale.metrics.Timer;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;
import io.teknek.metricsinflux.measurements.Measure;
import io.teknek.metricsinflux.measurements.Sender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class MeasurementReporter extends ScheduledReporter {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeasurementReporter.class);

    private final Sender sender;
    private final Clock clock;
    private final Map<String, String> baseTags;
    private final MetricMeasurementTransformer transformer;
    private final boolean dumpMetricNames;
    private final String dumpMetricNamesFile;
    private final Set<String> dumpedMetricNames = ConcurrentHashMap.newKeySet();

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer,
                               ScheduledExecutorService executor) {
        this(sender, registry, filter, rateUnit, durationUnit, clock, baseTags, transformer, executor, false, null);
    }

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer,
                               ScheduledExecutorService executor, boolean dumpMetricNames) {
        this(sender, registry, filter, rateUnit, durationUnit, clock, baseTags, transformer, executor, dumpMetricNames, null);
    }

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer,
                               ScheduledExecutorService executor, boolean dumpMetricNames, String dumpMetricNamesFile) {
        super(registry, "codahale-measurement-reporter", filter, rateUnit, durationUnit, executor);
        this.sender = sender;
        this.clock = clock;
        this.baseTags = new HashMap<>(baseTags);
        this.transformer = transformer;
        this.dumpMetricNames = dumpMetricNames;
        this.dumpMetricNamesFile = dumpMetricNamesFile;
    }

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer) {
        this(sender, registry, filter, rateUnit, durationUnit, clock, baseTags, transformer, false, null);
    }

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer,
                               boolean dumpMetricNames) {
        this(sender, registry, filter, rateUnit, durationUnit, clock, baseTags, transformer, dumpMetricNames, null);
    }

    public MeasurementReporter(Sender sender, MetricRegistry registry, MetricFilter filter,
                               TimeUnit rateUnit, TimeUnit durationUnit, Clock clock,
                               Map<String, String> baseTags, MetricMeasurementTransformer transformer,
                               boolean dumpMetricNames, String dumpMetricNamesFile) {
        super(registry, "codahale-measurement-reporter", filter, rateUnit, durationUnit);
        this.sender = sender;
        this.clock = clock;
        this.baseTags = new HashMap<>(baseTags);
        this.transformer = transformer;
        this.dumpMetricNames = dumpMetricNames;
        this.dumpMetricNamesFile = dumpMetricNamesFile;
    }

    @Override
    public void report(SortedMap<String, Gauge> gauges,
                       SortedMap<String, Counter> counters,
                       SortedMap<String, Histogram> histograms,
                       SortedMap<String, Meter> meters,
                       SortedMap<String, Timer> timers) {
        long timestamp = clock.getTime();

        if (dumpMetricNames) {
            dumpMetricNames("gauge", gauges.keySet());
            dumpMetricNames("counter", counters.keySet());
            dumpMetricNames("histogram", histograms.keySet());
            dumpMetricNames("meter", meters.keySet());
            dumpMetricNames("timer", timers.keySet());
        }

        gauges.forEach((name, gauge) -> {
            if (isValidMetricName(name)) {
                sender.send(fromGauge(name, gauge, timestamp));
            }
        });
        counters.forEach((name, counter) -> {
            if (isValidMetricName(name)) {
                sender.send(fromCounter(name, counter, timestamp));
            }
        });
        histograms.forEach((name, histogram) -> {
            if (isValidMetricName(name)) {
                sender.send(fromHistogram(name, histogram, timestamp));
            }
        });
        meters.forEach((name, meter) -> {
            if (isValidMetricName(name)) {
                sender.send(fromMeter(name, meter, timestamp));
            }
        });
        timers.forEach((name, timer) -> {
            if (isValidMetricName(name)) {
                sender.send(fromTimer(name, timer, timestamp));
            }
        });

        sender.flush();
    }

    private void dumpMetricNames(String metricType, Iterable<String> metricNames) {
        metricNames.forEach(metricName -> {
            String key = metricType + ":" + metricName;
            if (dumpedMetricNames.add(key)) {
                String line = "SPARK_METRIC_RAW " + metricType + " " + metricName;
                LOGGER.warn(line);
                if (dumpMetricNamesFile != null && !dumpMetricNamesFile.isBlank()) {
                    try {
                        Files.writeString(Path.of(dumpMetricNamesFile), line + System.lineSeparator(),
                                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    } catch (IOException e) {
                        LOGGER.warn("Could not write raw metric name to {}", dumpMetricNamesFile, e);
                    }
                }
            }
        });
    }

    public static boolean isValidMetricName(String metricName) {
        if (metricName == null || metricName.isBlank()) {
            LOGGER.warn("Discarding metric with blank name");
            return false;
        }
        if (metricName.contains("\n") || metricName.contains("\r")) {
            LOGGER.warn("Discarding metric '{}' because the name contains unsupported line protocol characters", metricName);
            return false;
        }
        return true;
    }

    private Map<String, String> tags(String metricName) {
        Map<String, String> tags = new HashMap<>(baseTags);
        Map<String, String> transformedTags = transformer.tags(metricName);
        if (transformedTags != null) {
            tags.putAll(transformedTags);
        }
        return tags;
    }

    private String measurementName(String metricName) {
        return transformer.measurementName(metricName);
    }

    private Measure fromTimer(String metricName, Timer timer, long timestamp) {
        Snapshot snapshot = timer.getSnapshot();
        return new Measure(measurementName(metricName))
                .timestamp(timestamp)
                .addTag(tags(metricName))
                .addValue("count", snapshot.size())
                .addValue("min", convertDuration(snapshot.getMin()))
                .addValue("max", convertDuration(snapshot.getMax()))
                .addValue("mean", convertDuration(snapshot.getMean()))
                .addValue("std-dev", convertDuration(snapshot.getStdDev()))
                .addValue("50-percentile", convertDuration(snapshot.getMedian()))
                .addValue("75-percentile", convertDuration(snapshot.get75thPercentile()))
                .addValue("95-percentile", convertDuration(snapshot.get95thPercentile()))
                .addValue("99-percentile", convertDuration(snapshot.get99thPercentile()))
                .addValue("999-percentile", convertDuration(snapshot.get999thPercentile()))
                .addValue("one-minute", convertRate(timer.getOneMinuteRate()))
                .addValue("five-minute", convertRate(timer.getFiveMinuteRate()))
                .addValue("fifteen-minute", convertRate(timer.getFifteenMinuteRate()))
                .addValue("mean-minute", convertRate(timer.getMeanRate()))
                .addValue("run-count", timer.getCount());
    }

    private Measure fromMeter(String metricName, Meter meter, long timestamp) {
        return new Measure(measurementName(metricName))
                .timestamp(timestamp)
                .addTag(tags(metricName))
                .addValue("count", meter.getCount())
                .addValue("one-minute", convertRate(meter.getOneMinuteRate()))
                .addValue("five-minute", convertRate(meter.getFiveMinuteRate()))
                .addValue("fifteen-minute", convertRate(meter.getFifteenMinuteRate()))
                .addValue("mean-minute", convertRate(meter.getMeanRate()));
    }

    private Measure fromHistogram(String metricName, Histogram histogram, long timestamp) {
        Snapshot snapshot = histogram.getSnapshot();
        return new Measure(measurementName(metricName))
                .timestamp(timestamp)
                .addTag(tags(metricName))
                .addValue("count", snapshot.size())
                .addValue("min", snapshot.getMin())
                .addValue("max", snapshot.getMax())
                .addValue("mean", snapshot.getMean())
                .addValue("std-dev", snapshot.getStdDev())
                .addValue("50-percentile", snapshot.getMedian())
                .addValue("75-percentile", snapshot.get75thPercentile())
                .addValue("95-percentile", snapshot.get95thPercentile())
                .addValue("99-percentile", snapshot.get99thPercentile())
                .addValue("999-percentile", snapshot.get999thPercentile())
                .addValue("run-count", histogram.getCount());
    }

    private Measure fromCounter(String metricName, Counter counter, long timestamp) {
        return new Measure(measurementName(metricName))
                .timestamp(timestamp)
                .addTag(tags(metricName))
                .addValue("count", counter.getCount());
    }

    private Measure fromGauge(String metricName, Gauge gauge, long timestamp) {
        Measure measure = new Measure(measurementName(metricName))
                .timestamp(timestamp)
                .addTag(tags(metricName));
        Object value = gauge.getValue();

        if (value == null) {
            return null;
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            measure.addValue("value", ((Number) value).longValue());
        } else if (value instanceof Float) {
            float floatValue = (Float) value;
            if (Float.isInfinite(floatValue) || Float.isNaN(floatValue)) {
                return null;
            }
            measure.addValue("value", floatValue);
        } else if (value instanceof Double) {
            double doubleValue = (Double) value;
            if (Double.isInfinite(doubleValue) || Double.isNaN(doubleValue)) {
                return null;
            }
            measure.addValue("value", doubleValue);
        } else {
            measure.addValue("value", String.valueOf(value));
        }

        return measure;
    }
}
