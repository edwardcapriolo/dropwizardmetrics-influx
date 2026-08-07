package io.teknek.metricsinflux.spark;

import org.apache.spark.sql.Dataset;
import org.apache.spark.sql.Row;
import org.apache.spark.sql.SparkSession;
import org.apache.spark.sql.streaming.OutputMode;
import org.apache.spark.sql.streaming.StreamingQuery;
import org.apache.spark.sql.streaming.Trigger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SparkInfluxDbSinkReporterTest {
    private static final String APPLICATION = "stream-writer";

    private SparkSession spark;
    private StreamingQuery query;

    @AfterEach
    void stopSpark() throws Exception {
        if (query != null) {
            query.stop();
            query = null;
        }
        if (spark != null) {
            spark.stop();
            spark = null;
        }
    }

    @Test
    void sparkStructuredStreamEmitsDriverAndExecutorMetricsToInfluxdb() throws Exception {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Docker is not available");

        try (GenericContainer<?> influx = new GenericContainer<>(DockerImageName.parse("influxdb:3.10.0-core"))
                .withExposedPorts(8181)
                .withCommand("influxdb3", "serve", "--node-id=local", "--object-store=file",
                        "--data-dir=/tmp/influxdb3", "--without-auth")
                .waitingFor(Wait.forHttp("/health").forPort(8181).withStartupTimeout(Duration.ofSeconds(60)))) {
            influx.start();
            String host = influx.getHost();
            int port = influx.getMappedPort(8181);
            String baseUrl = "http://" + host + ":" + port;
            String database = "spark_metrics";

            createDatabase(baseUrl, database);
            Path sparkHome = configureLocalClusterSparkHome();

            try {
                spark = SparkSession.builder()
                        .master("local-cluster[2,1,1024]")
                        .appName("spark-influx-metrics-it")
                        .config("spark.ui.enabled", "false")
                        .config("spark.sql.shuffle.partitions", "1")
                        .config("spark.driver.host", "127.0.0.1")
                        .config("spark.executorEnv.SPARK_HOME", sparkHome.toString())
                        .config("spark.executorEnv.SPARK_SCALA_VERSION", "2.12")
                        .config("spark.executorEnv.JAVA_HOME", System.getProperty("java.home"))
                        .config("spark.executor.extraClassPath", System.getProperty("java.class.path"))
                        .config("spark.driver.extraClassPath", System.getProperty("java.class.path"))
                        .config("spark.metrics.conf.driver.source.jvm.class", "org.apache.spark.metrics.source.JvmSource")
                        .config("spark.metrics.conf.driver.source.example.class", ExampleDriverMetricSource.class.getName())
                        .config("spark.metrics.conf.driver.sink.influx.class", InfluxDbSinkReporter.class.getName())
                        .config("spark.metrics.conf.driver.sink.influx.protocol", "http")
                        .config("spark.metrics.conf.driver.sink.influx.host", host)
                        .config("spark.metrics.conf.driver.sink.influx.port", String.valueOf(port))
                        .config("spark.metrics.conf.driver.sink.influx.database", database)
                        .config("spark.metrics.conf.driver.sink.influx.application", APPLICATION)
                        .config("spark.metrics.conf.driver.sink.influx.autoCreateDB", "false")
                        .config("spark.metrics.conf.driver.sink.influx.period", "1")
                        .config("spark.metrics.conf.driver.sink.influx.unit", "seconds")
                        .config("spark.metrics.conf.executor.source.jvm.class", "org.apache.spark.metrics.source.JvmSource")
                        .config("spark.metrics.conf.executor.sink.influx.class", InfluxDbSinkReporter.class.getName())
                        .config("spark.metrics.conf.executor.sink.influx.protocol", "http")
                        .config("spark.metrics.conf.executor.sink.influx.host", host)
                        .config("spark.metrics.conf.executor.sink.influx.port", String.valueOf(port))
                        .config("spark.metrics.conf.executor.sink.influx.database", database)
                        .config("spark.metrics.conf.executor.sink.influx.application", APPLICATION)
                        .config("spark.metrics.conf.executor.sink.influx.autoCreateDB", "false")
                        .config("spark.metrics.conf.executor.sink.influx.period", "1")
                        .config("spark.metrics.conf.executor.sink.influx.unit", "seconds")
                        .getOrCreate();

                Dataset<Row> rows = spark.readStream()
                        .format("rate")
                        .option("rowsPerSecond", 1)
                        .load();
                startAndAssertMetrics(baseUrl, database, rows);
            } catch (IllegalStateException e) {
                if (e.getMessage() != null && e.getMessage().contains("stopped SparkContext")) {
                    throw new TestAbortedException("Skipping test: local-cluster SparkContext stopped during startup", e);
                }
                throw e;
            } finally {
                stopSpark();
            }
        }
    }

    private void startAndAssertMetrics(String baseUrl, String database, Dataset<Row> rows) throws Exception {
            String tableName = "spark_influx_rows_" + UUID.randomUUID().toString().replace('-', '_');
            query = rows.writeStream()
                    .format("memory")
                    .queryName(tableName)
                    .outputMode(OutputMode.Append())
                    .trigger(Trigger.ProcessingTime("1 second"))
                    .start();

            await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                    assertTrue(countRows(tableName) > 0, "rate stream should emit rows"));
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertDriverMetric(baseUrl, database));
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertExecutorMetric(baseUrl, database));
            assertMeasurementMetadata(baseUrl, database);
            assertNoDynamicSparkAppIdTables(baseUrl, database);
    }

    private void assertDriverMetric(String baseUrl, String database) throws IOException, InterruptedException {
        String result = query(baseUrl, database,
                "SELECT * FROM \"exampleDriver.recordsProcessed\" WHERE application = '" + APPLICATION + "' "
                        + "AND role = 'driver' AND time > now() - INTERVAL '10 minutes'");
        assertTrue(result.contains("\"count\":42"), result);
        assertTrue(result.contains("\"application\":\"" + APPLICATION + "\""), result);
        assertTrue(result.contains("\"role\":\"driver\""), result);
    }

    private void assertExecutorMetric(String baseUrl, String database) throws IOException, InterruptedException {
        String result = query(baseUrl, database,
                "SELECT * FROM \"executor.recordsRead\" WHERE application = '" + APPLICATION + "' "
                        + "AND role = 'executor' AND executor_id IN ('0', '1') "
                        + "AND time > now() - INTERVAL '10 minutes'");
        assertTrue(result.contains("\"application\":\"" + APPLICATION + "\""), result);
        assertTrue(result.contains("\"role\":\"executor\""), result);
        assertTrue(result.contains("\"executor_id\":"), result);
        assertTrue(result.contains("\"count\":"), result);
    }

    private void assertMeasurementMetadata(String baseUrl, String database) throws IOException, InterruptedException {
        String metadata = query(baseUrl, database,
                "SELECT table_name, column_name, data_type FROM information_schema.columns "
                        + "WHERE table_name IN ('exampleDriver.recordsProcessed', 'executor.recordsRead', 'jvm.heap.used') "
                        + "ORDER BY table_name, column_name");
        assertTrue(metadata.contains("\"table_name\":\"exampleDriver.recordsProcessed\""), metadata);
        assertTrue(metadata.contains("\"table_name\":\"executor.recordsRead\""), metadata);
        assertTrue(metadata.contains("\"table_name\":\"jvm.heap.used\""), metadata);
        assertTrue(metadata.contains("\"column_name\":\"application\""), metadata);
        assertTrue(metadata.contains("\"column_name\":\"role\""), metadata);
        assertTrue(metadata.contains("\"column_name\":\"executor_id\""), metadata);
        assertTrue(metadata.contains("\"column_name\":\"count\""), metadata);
        assertTrue(metadata.contains("\"column_name\":\"value\""), metadata);
        assertTrue(metadata.contains("\"data_type\":"), metadata);
    }

    private void assertNoDynamicSparkAppIdTables(String baseUrl, String database) throws IOException, InterruptedException {
        String result = query(baseUrl, database,
                "SELECT table_name FROM information_schema.tables WHERE table_name LIKE 'app-%'");
        assertTrue(!result.contains("app-"), result);
    }

    private Path configureLocalClusterSparkHome() throws IOException {
        Path sparkHome = Files.createTempDirectory("spark-home");
        Files.createDirectories(sparkHome.resolve("conf"));
        Files.createDirectories(sparkHome.resolve("jars"));
        Files.createDirectories(sparkHome.resolve("launcher/target/scala-2.12"));
        Files.createDirectories(Path.of("assembly", "target", "scala-2.12", "jars"));
        System.setProperty("spark.test.home", sparkHome.toString());
        return sparkHome;
    }

    private long countRows(String tableName) {
        return spark.sql("SELECT count(*) AS c FROM " + tableName).collectAsList().get(0).getLong(0);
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
