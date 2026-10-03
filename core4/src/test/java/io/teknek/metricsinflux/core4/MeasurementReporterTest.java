package io.teknek.metricsinflux.core4;

import com.codahale.metrics.Clock;
import com.codahale.metrics.Gauge;
import com.codahale.metrics.MetricFilter;
import com.codahale.metrics.MetricRegistry;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;
import io.teknek.metricsinflux.measurements.Measure;
import io.teknek.metricsinflux.measurements.Sender;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeasurementReporterTest {
    @Test
    void reportConvertsCodahaleMetricsToReusableMeasures() {
        MetricRegistry registry = new MetricRegistry();
        registry.counter("spark.records.total").inc(3);
        registry.register("spark.batch.size", (Gauge<Integer>) () -> 12);
        ListSender sender = new ListSender();

        MeasurementReporter reporter = new MeasurementReporter(sender, registry, MetricFilter.ALL,
                TimeUnit.SECONDS, TimeUnit.MILLISECONDS, new FixedClock(1234L),
                Map.of("component", "spark"), MetricMeasurementTransformer.NOOP);

        reporter.report();

        assertEquals(2, sender.measures.size());
        assertTrue(hasMeasure(sender.measures, new ExpectedMeasure("spark.records.total", "count", "3i")));
        assertTrue(hasMeasure(sender.measures, new ExpectedMeasure("spark.batch.size", "value", "12i")));
        sender.measures.forEach(measure -> {
            assertEquals("spark", measure.getTags().get("component"));
            assertEquals(1234L, measure.getTimestamp());
        });
    }

    @Test
    void reportAcceptsJvmCodeHeapMetricName() {
        MetricRegistry registry = new MetricRegistry();
        String metricName = "jvm.memory.pools.CodeHeap-'non-nmethods'.committed";
        registry.counter(metricName).inc();
        ListSender sender = new ListSender();

        MeasurementReporter reporter = new MeasurementReporter(sender, registry, MetricFilter.ALL,
                TimeUnit.SECONDS, TimeUnit.MILLISECONDS, new FixedClock(1234L),
                Map.of(), MetricMeasurementTransformer.NOOP);

        reporter.report();

        assertTrue(hasMeasure(sender.measures, new ExpectedMeasure(metricName, "count", "1i")));
    }

    private record ExpectedMeasure(String name, String field, String value) {
    }

    private boolean hasMeasure(List<Measure> measures, ExpectedMeasure expected) {
        return measures.stream().anyMatch(measure -> expected.name().equals(measure.getName())
                && expected.value().equals(measure.getValues().get(expected.field())));
    }

    private static class ListSender implements Sender {
        private final List<Measure> measures = new ArrayList<>();

        @Override
        public void flush() {
        }

        @Override
        public void send(Measure measure) {
            if (measure != null) {
                measures.add(measure);
            }
        }

        @Override
        public void send(Collection<Measure> measures) {
            if (measures != null) {
                this.measures.addAll(measures);
            }
        }

        @Override
        public void close() throws IOException {
            measures.clear();
        }
    }

    private static class FixedClock extends Clock {
        private final long time;

        private FixedClock(long time) {
            this.time = time;
        }

        @Override
        public long getTick() {
            return TimeUnit.MILLISECONDS.toNanos(time);
        }

        @Override
        public long getTime() {
            return time;
        }
    }
}
