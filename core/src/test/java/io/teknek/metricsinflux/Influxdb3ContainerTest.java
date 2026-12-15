package io.teknek.metricsinflux;

import io.dropwizard.metrics5.Gauge;
import io.dropwizard.metrics5.Histogram;
import io.dropwizard.metrics5.Meter;
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.ScheduledReporter;
import io.dropwizard.metrics5.Timer;
import io.teknek.metricsinflux.measurements.HttpInlinerSender;
import io.teknek.metricsinflux.measurements.Measure;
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

import static org.junit.jupiter.api.Assertions.assertTrue;

public class Influxdb3ContainerTest {

    @Test
    public void reporterWritesLineProtocolToInfluxdb3() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");

        try (GenericContainer<?> influx = new GenericContainer<>(DockerImageName.parse("influxdb:3.10.0-core"))
                .withExposedPorts(8181)
                .withCommand("influxdb3", "serve", "--node-id=local", "--object-store=file", "--data-dir=/tmp/influxdb3", "--without-auth")
                .waitingFor(Wait.forHttp("/health").forPort(8181).withStartupTimeout(Duration.ofSeconds(60)))) {
            influx.start();
            String host = influx.getHost();
            int port = influx.getMappedPort(8181);
            String baseUrl = "http://" + host + ":" + port;

            createDatabase(baseUrl, "recommend");

            MetricRegistry registry = new MetricRegistry();
            registry.counter("smoke.counter").inc();
            registry.registerGauge(taggedMetricName("tagged.gauge", "gauge"), (Gauge<Integer>) () -> 42);
            registry.counter(taggedMetricName("tagged.counter", "counter")).inc();
            Meter meter = registry.meter(taggedMetricName("tagged.meter", "meter"));
            meter.mark(3);
            Histogram histogram = registry.histogram(taggedMetricName("tagged.histogram", "histogram"));
            histogram.update(11);
            histogram.update(12);
            Timer timer = registry.timer(taggedMetricName("tagged.timer", "timer"));
            timer.update(25, TimeUnit.MILLISECONDS);

            ScheduledReporter reporter = InfluxdbReporter.forRegistry(registry)
                    .protocol(new HttpInfluxdbProtocol("http", host, port, null, null, "recommend"))
                    .withAutoCreateDB(false)
                    .convertRatesTo(TimeUnit.SECONDS)
                    .convertDurationsTo(TimeUnit.MILLISECONDS)
                    .build();

            reporter.report();

            String query = query(baseUrl, "recommend", "SELECT * FROM \"smoke.counter\" WHERE time > now() - INTERVAL '10 minutes'");
            assertTrue(query.contains("\"count\":1"), query);

            assertTaggedMetric(baseUrl, "recommend", "tagged.gauge", "gauge", "\"value\":42");
            assertTaggedMetric(baseUrl, "recommend", "tagged.counter", "counter", "\"count\":1");
            assertTaggedMetric(baseUrl, "recommend", "tagged.meter", "meter", "\"count\":3");
            assertTaggedMetric(baseUrl, "recommend", "tagged.histogram", "histogram", "\"count\":2");
            assertTaggedMetric(baseUrl, "recommend", "tagged.timer", "timer", "\"count\":1");
        }
    }

    @Test
    public void rejectsIntegerThenDoubleForSameFieldAndBlacklistsTheMetric() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");

        try (GenericContainer<?> influx = new GenericContainer<>(DockerImageName.parse("influxdb:3.10.0-core"))
                .withExposedPorts(8181)
                .withCommand("influxdb3", "serve", "--node-id=local", "--object-store=file", "--data-dir=/tmp/influxdb3", "--without-auth")
                .waitingFor(Wait.forHttp("/health").forPort(8181).withStartupTimeout(Duration.ofSeconds(60)))) {
            influx.start();
            String host = influx.getHost();
            int port = influx.getMappedPort(8181);
            String baseUrl = "http://" + host + ":" + port;
            String database = "conflict_test";
            createDatabase(baseUrl, database);

            HttpInlinerSender sender = new HttpInlinerSender(
                    new HttpInfluxdbProtocol("http", host, port, null, null, database), 1, 60_000);

            sender.send(new Measure("same_measurement", 5));
            sender.flush();

            sender.send(new Measure("same_measurement", 5.5));
            sender.flush();

            String result = query(baseUrl, database,
                    "SELECT * FROM \"same_measurement\" WHERE time > now() - INTERVAL '10 minutes'");
            assertTrue(result.contains("\"value\":5"), result);
            org.junit.jupiter.api.Assertions.assertFalse(result.contains("5.5"), result);

            sender.send(new Measure("same_measurement", 5.5));
            sender.flush();
            String afterBlacklist = query(baseUrl, database,
                    "SELECT * FROM \"same_measurement\" WHERE time > now() - INTERVAL '10 minutes'");
            assertTrue(afterBlacklist.equals(result), afterBlacklist);
        }
    }

    private MetricName taggedMetricName(String measurement, String metricType) {
        return MetricName.build(measurement).tagged(
                "suite", "native_tags",
                "metric_type", metricType,
                "cluster", "cluster-xyz"
        );
    }

    private void assertTaggedMetric(String baseUrl, String database, String measurement,
                                    String metricType, String expectedField)
            throws IOException, InterruptedException {
        String result = query(baseUrl, database, "SELECT * FROM \"" + measurement + "\" "
                + "WHERE suite = 'native_tags' "
                + "AND metric_type = '" + metricType + "' "
                + "AND cluster = 'cluster-xyz' "
                + "AND time > now() - INTERVAL '10 minutes'");
        assertTrue(result.contains("\"suite\":\"native_tags\""), result);
        assertTrue(result.contains("\"metric_type\":\"" + metricType + "\""), result);
        assertTrue(result.contains("\"cluster\":\"cluster-xyz\""), result);
        assertTrue(result.contains(expectedField), result);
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
