package io.teknek.metricsinflux.measurements;

import io.dropwizard.metrics5.Clock;
import io.dropwizard.metrics5.Counter;
import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Histogram;
import io.dropwizard.metrics5.Meter;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.Timer;
import io.teknek.metricsinflux.HttpInfluxdbProtocol;
import io.teknek.metricsinflux.SortedMaps;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static io.teknek.metricsinflux.SortedMaps.singleton;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeasurementReporterInfluxDbIT {
    private static final String METRIC_NAME = "jvm.memory.pools.CodeHeap-'non-nmethods'.committed";

    @Test
    void influxDbAcceptsJvmCodeHeapMetricNameFromMeasurementReporter() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");

        try (GenericContainer<?> influx = new GenericContainer<>(DockerImageName.parse("influxdb:3.10.0-core"))
                .withExposedPorts(8181)
                .withCommand("influxdb3", "serve", "--node-id=local", "--object-store=file",
                        "--data-dir=/tmp/influxdb3", "--without-auth")
                .waitingFor(Wait.forHttp("/health").forPort(8181).withStartupTimeout(Duration.ofSeconds(60)))) {
            influx.start();
            String baseUrl = "http://" + influx.getHost() + ":" + influx.getMappedPort(8181);
            String database = "metrics";
            createDatabase(baseUrl, database);

            MetricRegistry registry = new MetricRegistry();
            HttpInlinerSender sender = new HttpInlinerSender(new HttpInfluxdbProtocol(
                    "http", influx.getHost(), influx.getMappedPort(8181), null, null, database));
            MeasurementReporter reporter = new MeasurementReporter(sender, registry, null, TimeUnit.SECONDS,
                    TimeUnit.MILLISECONDS, Clock.defaultClock(), java.util.Collections.emptyMap(),
                    MetricMeasurementTransformer.NOOP);
            Counter counter = new Counter();
            counter.inc();

            reporter.report(SortedMaps.<MetricName, Gauge<?>>empty(), singleton(MetricName.build(METRIC_NAME), counter),
                    SortedMaps.<MetricName, Histogram>empty(), SortedMaps.<MetricName, Meter>empty(),
                    SortedMaps.<MetricName, Timer>empty());

            String result = query(baseUrl, database,
                    "SELECT * FROM \"" + METRIC_NAME + "\" WHERE time > now() - INTERVAL '10 minutes'");
            assertTrue(result.contains("\"count\":1"), result);
        }
    }

    private void createDatabase(String baseUrl, String database) throws IOException, InterruptedException {
        String body = "{\"db\":\"" + database + "\",\"retention_period\":\"32d\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v3/configure/database"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 && response.statusCode() != 409) {
            throw new AssertionError("Could not create database: status=" + response.statusCode() + " body=" + response.body());
        }
    }

    private String query(String baseUrl, String database, String sql) throws IOException, InterruptedException {
        String body = "{\"db\":\"" + jsonEscape(database) + "\",\"format\":\"json\",\"params\":{},\"q\":\""
                + jsonEscape(sql) + "\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v3/query_sql"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new AssertionError("Could not query database: status=" + response.statusCode() + " body=" + response.body());
        }
        return response.body();
    }

    private String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
