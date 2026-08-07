package io.teknek.metricsinflux.spark;

import com.codahale.metrics.Counter;
import com.codahale.metrics.MetricRegistry;
import org.apache.spark.metrics.source.Source;

public class ExampleDriverMetricSource implements Source {
    private final MetricRegistry registry = new MetricRegistry();

    public ExampleDriverMetricSource() {
        Counter recordsProcessed = registry.counter("recordsProcessed");
        recordsProcessed.inc(42);
    }

    @Override
    public String sourceName() {
        return "exampleDriver";
    }

    @Override
    public MetricRegistry metricRegistry() {
        return registry;
    }
}
