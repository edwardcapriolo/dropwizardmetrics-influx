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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SparkRawMetricNameDumpTest {
    private SparkSession spark;
    private StreamingQuery query;

    @AfterEach
    void stopSpark() throws Exception {
        if (query != null) {
            query.stop();
        }
        if (spark != null) {
            spark.stop();
        }
    }

    @Test
    void dumpRawSparkMetricNamesFromRateStream() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("dumpSparkMetricNames"),
                "Set -DdumpSparkMetricNames=true to dump raw Spark metric names");
        Files.createDirectories(Path.of("assembly", "target", "scala-2.12", "jars"));
        String dumpFile = Path.of("target", "spark-raw-metric-names.txt").toAbsolutePath().toString();

        spark = SparkSession.builder()
                .master("local-cluster[2,1,1024]")
                .appName("spark-raw-metric-name-dump")
                .config("spark.ui.enabled", "false")
                .config("spark.sql.shuffle.partitions", "1")
                .config("spark.driver.host", "127.0.0.1")
                .config("spark.executor.extraClassPath", System.getProperty("java.class.path"))
                .config("spark.driver.extraClassPath", System.getProperty("java.class.path"))
                .config("spark.metrics.conf.driver.source.jvm.class", "org.apache.spark.metrics.source.JvmSource")
                .config("spark.metrics.conf.driver.source.example.class", ExampleDriverMetricSource.class.getName())
                .config("spark.metrics.conf.driver.sink.influx.class", InfluxDbSinkReporter.class.getName())
                .config("spark.metrics.conf.driver.sink.influx.protocol", "http")
                .config("spark.metrics.conf.driver.sink.influx.host", "127.0.0.1")
                .config("spark.metrics.conf.driver.sink.influx.port", "9")
                .config("spark.metrics.conf.driver.sink.influx.database", "metrics")
                .config("spark.metrics.conf.driver.sink.influx.autoCreateDB", "false")
                .config("spark.metrics.conf.driver.sink.influx.dumpMetricNames", "true")
                .config("spark.metrics.conf.driver.sink.influx.dumpMetricNamesFile", dumpFile)
                .config("spark.metrics.conf.driver.sink.influx.sendMetrics", "false")
                .config("spark.metrics.conf.driver.sink.influx.connectTimeout", "1")
                .config("spark.metrics.conf.driver.sink.influx.readTimeout", "1")
                .config("spark.metrics.conf.driver.sink.influx.period", "1")
                .config("spark.metrics.conf.driver.sink.influx.unit", "seconds")
                .config("spark.metrics.conf.executor.source.jvm.class", "org.apache.spark.metrics.source.JvmSource")
                .config("spark.metrics.conf.executor.sink.influx.class", InfluxDbSinkReporter.class.getName())
                .config("spark.metrics.conf.executor.sink.influx.protocol", "http")
                .config("spark.metrics.conf.executor.sink.influx.host", "127.0.0.1")
                .config("spark.metrics.conf.executor.sink.influx.port", "9")
                .config("spark.metrics.conf.executor.sink.influx.database", "metrics")
                .config("spark.metrics.conf.executor.sink.influx.autoCreateDB", "false")
                .config("spark.metrics.conf.executor.sink.influx.dumpMetricNames", "true")
                .config("spark.metrics.conf.executor.sink.influx.dumpMetricNamesFile", dumpFile)
                .config("spark.metrics.conf.executor.sink.influx.sendMetrics", "false")
                .config("spark.metrics.conf.executor.sink.influx.connectTimeout", "1")
                .config("spark.metrics.conf.executor.sink.influx.readTimeout", "1")
                .config("spark.metrics.conf.executor.sink.influx.period", "1")
                .config("spark.metrics.conf.executor.sink.influx.unit", "seconds")
                .getOrCreate();

        Dataset<Row> rows = spark.readStream()
                .format("rate")
                .option("rowsPerSecond", 10)
                .load();
        String tableName = "spark_metric_dump_rows_" + UUID.randomUUID().toString().replace('-', '_');
        query = rows.writeStream()
                .format("memory")
                .queryName(tableName)
                .outputMode(OutputMode.Append())
                .trigger(Trigger.ProcessingTime("1 second"))
                .start();

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertTrue(countRows(tableName) > 0, "rate stream should emit rows"));
        Thread.sleep(5_000L);
    }

    private long countRows(String tableName) {
        return spark.sql("SELECT count(*) AS c FROM " + tableName).collectAsList().get(0).getLong(0);
    }
}
