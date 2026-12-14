# dropwizardmetrics-influx

InfluxDB line protocol reporter for Dropwizard Metrics 5.

## Modules

- `core`: reporter implementation and measurement transformation support.
- `metrics-jvm-tagged`: JVM metric sets for Dropwizard Metrics 5 that use tags
  for InfluxDB-friendly dimensions. See [`metrics-jvm-tagged/README.md`](metrics-jvm-tagged/README.md).
- `core4`: reporter implementation for Codahale Metrics 4, reusing `core` protocol and line protocol serialization.
- `spark`: Spark metrics sink for Spark 3.5.x, backed by `core4`. See [`spark/README.md`](spark/README.md).

## Spark Metrics Sink

Use `dropwizardmetrics-influx-spark` with Spark's metrics configuration. The Spark adapter delegates to `dropwizardmetrics-influx-core4`, which is this repo's Metrics 4 port and reuses the `core` InfluxDB protocol, sender, and line protocol serialization.

Example driver and executor configuration:

```properties
spark.metrics.conf.driver.sink.influx.class=io.teknek.metricsinflux.spark.InfluxDbSinkReporter
spark.metrics.conf.driver.sink.influx.protocol=http
spark.metrics.conf.driver.sink.influx.host=influxdb
spark.metrics.conf.driver.sink.influx.port=8086
spark.metrics.conf.driver.sink.influx.database=metrics
spark.metrics.conf.driver.sink.influx.application=stream-writer
spark.metrics.conf.driver.sink.influx.period=10
spark.metrics.conf.driver.sink.influx.unit=seconds

spark.metrics.conf.executor.sink.influx.class=io.teknek.metricsinflux.spark.InfluxDbSinkReporter
spark.metrics.conf.executor.sink.influx.protocol=http
spark.metrics.conf.executor.sink.influx.host=influxdb
spark.metrics.conf.executor.sink.influx.port=8086
spark.metrics.conf.executor.sink.influx.database=metrics
spark.metrics.conf.executor.sink.influx.application=stream-writer
spark.metrics.conf.executor.sink.influx.period=10
spark.metrics.conf.executor.sink.influx.unit=seconds
```

The Spark sink uses a basic transformer by default. It rewrites Spark Metrics 4 names from:

```text
<spark-app-id>.<driver|executor-id>.<metric-name>
```

To:

```text
measurement=<metric-name>
tags=application,role[,executor_id]
```

Examples:

```text
app-20260807163931-0000.driver.jvm.heap.used
```

becomes measurement `jvm.heap.used` with tags `application=stream-writer,role=driver`.

```text
app-20260807163931-0000.1.executor.recordsRead
```

becomes measurement `executor.recordsRead` with tags `application=stream-writer,role=executor,executor_id=1`.

Set `includeExecutorId=false` to omit the executor id tag.

To dump raw Spark metric names while a local rate stream runs:

```bash
mvn -pl spark -am -Dtest=SparkRawMetricNameDumpTest -Dsurefire.failIfNoSpecifiedTests=false -DdumpSparkMetricNames=true test
```

The diagnostic test sets `sendMetrics=false`, so it does not need an InfluxDB server.
It also writes raw names to `spark/target/spark-raw-metric-names.txt`.

## Spark Driver Metrics

Custom driver-level metrics can be exposed by adding a Spark metrics `Source` in the application jar and enabling it for the driver metrics instance.

```java
package com.example.metrics;

import com.codahale.metrics.Counter;
import com.codahale.metrics.MetricRegistry;
import org.apache.spark.metrics.source.Source;

public class DriverMetricSource implements Source {
    private final MetricRegistry registry = new MetricRegistry();
    private final Counter recordsProcessed = registry.counter("recordsProcessed");

    public void markRecordProcessed() {
        recordsProcessed.inc();
    }

    @Override
    public String sourceName() {
        return "streamWriter";
    }

    @Override
    public MetricRegistry metricRegistry() {
        return registry;
    }
}
```

Configure Spark to load the source on the driver:

```properties
spark.metrics.conf.driver.source.streamWriter.class=com.example.metrics.DriverMetricSource
```

Spark emits that metric as a driver metric:

```text
<spark-app-id>.driver.streamWriter.recordsProcessed
```

The Spark transformer should strip `<spark-app-id>`, tag `role=driver`, and write `streamWriter.recordsProcessed` as the stable measurement name.
