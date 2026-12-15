package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.ScheduledReporter;
import io.teknek.metricsinflux.HttpInfluxdbProtocol;
import io.teknek.metricsinflux.InfluxdbReporter;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TaggedJvmMetricsInfluxDbTest {
    @Test
    void taggedJvmMetricsAreWrittenToStableInfluxMeasurements() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");

        try (GenericContainer<?> influx = new GenericContainer<>(DockerImageName.parse("influxdb:3.10.0-core"))
                .withExposedPorts(8181)
                .withCommand("influxdb3", "serve", "--node-id=local", "--object-store=file",
                        "--data-dir=/tmp/influxdb3", "--without-auth")
                .waitingFor(Wait.forHttp("/health").forPort(8181).withStartupTimeout(Duration.ofSeconds(60)))) {
            influx.start();
            String baseUrl = "http://" + influx.getHost() + ":" + influx.getMappedPort(8181);
            createDatabase(baseUrl, "jvm_metrics");

            MetricRegistry registry = new MetricRegistry();
            registry.registerAll(MetricName.build("jvm.memory"), new MemoryUsageGaugeSet());
            registry.registerAll(MetricName.build("jvm.gc"), new GarbageCollectorMetricSet());
            registry.registerAll(MetricName.build("jvm.threads"), new ThreadStatesGaugeSet());
            registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());
            registry.registerAll(MetricName.build("jvm.buffers"),
                    new BufferPoolMetricSet(ManagementFactory.getPlatformMBeanServer()));

            ScheduledReporter reporter = InfluxdbReporter.forRegistry(registry)
                    .protocol(new HttpInfluxdbProtocol("http", influx.getHost(), influx.getMappedPort(8181),
                            null, null, "jvm_metrics"))
                    .withAutoCreateDB(false)
                    .convertRatesTo(TimeUnit.SECONDS)
                    .convertDurationsTo(TimeUnit.MILLISECONDS)
                    .build();
            reporter.report();
            reporter.close();

            String memory = query(baseUrl, "jvm_metrics",
                    "SELECT * FROM \"jvm.memory\" WHERE pool IS NOT NULL "
                            + "AND time > now() - INTERVAL '10 minutes'");
            assertTrue(memory.contains("\"pool\":"), memory);
            assertTrue(memory.contains("\"statistic\":"), memory);

            assertTaggedMeasurement(baseUrl, "jvm_metrics", "jvm.gc", "collector", "statistic");
            assertTaggedMeasurement(baseUrl, "jvm_metrics", "jvm.threads", "state", "statistic");
            assertTaggedMeasurement(baseUrl, "jvm_metrics", "jvm.fd", "statistic");
            assertTaggedMeasurement(baseUrl, "jvm_metrics", "jvm.buffers", "pool", "statistic");
        }
    }

    private void assertTaggedMeasurement(String baseUrl, String database, String measurement,
                                         String... tags) throws IOException, InterruptedException {
        String result = query(baseUrl, database,
                "SELECT * FROM \"" + measurement + "\" WHERE time > now() - INTERVAL '10 minutes'");
        for (String tag : tags) {
            assertTrue(result.contains("\"" + tag + "\":"), result);
        }
    }

    private void createDatabase(String baseUrl, String database) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v3/configure/database"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"db\":\"" + database
                        + "\",\"retention_period\":\"32d\"}"))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 && response.statusCode() != 409) {
            throw new AssertionError("Could not create database: status=" + response.statusCode()
                    + " body=" + response.body());
        }
    }

    private String query(String baseUrl, String database, String sql) throws IOException, InterruptedException {
        String body = "{\"db\":\"" + database + "\",\"format\":\"json\",\"params\":{},\"q\":\""
                + sql.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/v3/query_sql"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new AssertionError("Could not query database: status=" + response.statusCode()
                    + " body=" + response.body());
        }
        return response.body();
    }
}
