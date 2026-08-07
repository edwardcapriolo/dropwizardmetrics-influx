package io.teknek.metricsinflux.core4;

import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.ScheduledReporter;
import io.teknek.metricsinflux.HttpInfluxdbProtocol;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class InfluxdbReporterBuilderTest {
    @Test
    void builderAcceptsDefaultTagProvider() {
        AtomicInteger calls = new AtomicInteger();

        ScheduledReporter reporter = InfluxdbReporter.forRegistry(new MetricRegistry())
                .withAutoCreateDB(false)
                .protocol(new HttpInfluxdbProtocol())
                .withDefaultTagProvider(() -> {
                    calls.incrementAndGet();
                    return Map.of("cluster", "tuna", "zone", "us-central1-a");
                })
                .build();

        assertNotNull(reporter);
        org.junit.jupiter.api.Assertions.assertEquals(1, calls.get());
    }

    @Test
    void invalidDefaultTagProviderValueDoesNotPreventBuild() {
        ScheduledReporter reporter = InfluxdbReporter.forRegistry(new MetricRegistry())
                .withAutoCreateDB(false)
                .protocol(new HttpInfluxdbProtocol())
                .withDefaultTagProvider(() -> Map.of("cluster", ""))
                .build();

        assertNotNull(reporter);
    }
}
