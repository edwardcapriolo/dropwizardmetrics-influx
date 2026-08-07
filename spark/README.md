# dropwizardmetrics-influx-spark

Spark integration for `dropwizardmetrics-influx`.

This module provides a Spark Metrics `Sink` for Spark 3.5.x, which still uses Codahale/Dropwizard Metrics 4 (`com.codahale.metrics`). The main `core` module targets Dropwizard Metrics 5, so Spark needs this adapter plus the `core4` Metrics 4 reporter.

## Attribution

Portions of the Spark sink idea and initial shape were based on Bohora Maya's `spark-influx-reporter` work:

https://github.com/bohoramaya/spark-influx-reporter

This repository keeps the implementation self-contained and does not depend on that project.

## Modules Used

The Spark sink depends on:

- `dropwizardmetrics-influx-core`: shared InfluxDB protocol, sender, and line protocol serialization.
- `dropwizardmetrics-influx-core4`: Metrics 4 reporter implementation.
- `dropwizardmetrics-influx-spark`: Spark `Sink` adapter and Spark metric-name transformer.

## Why This Exists

Spark 3.5.x uses Metrics 4 types such as:

```java
com.codahale.metrics.MetricRegistry
```

The main reporter uses Metrics 5 types such as:

```java
io.dropwizard.metrics5.MetricRegistry
```

Those APIs are not interchangeable. This module lets Spark load a Metrics 4 sink while still reusing the shared InfluxDB writing code from `core`.

## Installation On Spark Kubernetes

The sink class must be available when Spark initializes its metrics system. In Kubernetes cluster mode, the safest approach is to bake the jars into the Spark image under `/opt/spark/jars`.

Add these jars to the image:

```text
/opt/spark/jars/dropwizardmetrics-influx-core-<version>.jar
/opt/spark/jars/dropwizardmetrics-influx-core4-<version>.jar
/opt/spark/jars/dropwizardmetrics-influx-spark-<version>.jar
```

Do not rely on `--jars` alone until that path is proven in your cluster. Spark metrics sinks are loaded early during Spark startup, and image-baked jars avoid classpath timing problems.

### Jib Example

If your app image is built with Jib from a Spark base image, copy the reporter jars into `/opt/spark/jars`:

```xml
<extraDirectories>
    <paths>
        <path>
            <from>target</from>
            <into>/opt/spark</into>
            <includes>your-app-${project.version}.jar</includes>
        </path>
        <path>
            <from>target/metrics-influx</from>
            <into>/opt/spark/jars</into>
            <includes>
                <include>dropwizardmetrics-influx-core-*.jar</include>
                <include>dropwizardmetrics-influx-core4-*.jar</include>
                <include>dropwizardmetrics-influx-spark-*.jar</include>
            </includes>
        </path>
    </paths>
</extraDirectories>
```

Use `maven-dependency-plugin` or your existing build pipeline to place the reporter jars in `target/metrics-influx` before `jib:build`.

## Required Spark Configuration

Configure both driver and executor sinks:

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

For production, set `application` explicitly. Spark metrics sinks can be constructed before every Spark runtime property is finalized, so relying on inferred app names is best-effort only.

## JVM Metrics

To include JVM metrics:

```properties
spark.metrics.conf.driver.source.jvm.class=org.apache.spark.metrics.source.JvmSource
spark.metrics.conf.executor.source.jvm.class=org.apache.spark.metrics.source.JvmSource
```

## HTTPS And CA Certificates

Use HTTPS and a custom CA certificate:

```properties
spark.metrics.conf.driver.sink.influx.protocol=https
spark.metrics.conf.driver.sink.influx.caCertificate=/etc/influx/ca.crt
spark.metrics.conf.executor.sink.influx.protocol=https
spark.metrics.conf.executor.sink.influx.caCertificate=/etc/influx/ca.crt
```

Mount the certificate into both driver and executor pods.

## Metric Name Transformation

Spark Metrics 4 emits names like:

```text
<spark-app-id>.<driver|executor-id>.<metric-name>
```

Examples:

```text
app-20260807163931-0000.driver.jvm.heap.used
app-20260807163931-0000.1.executor.recordsRead
```

The default Spark transformer keeps the basic contract simple:

- Drops the dynamic Spark app id.
- Adds `application=<configured application>`.
- Adds `role=driver` for driver metrics.
- Adds `role=executor` and `executor_id=<id>` for executor metrics.
- Leaves the remaining metric name unchanged as the InfluxDB measurement name.

Examples:

```text
app-20260807163931-0000.driver.jvm.heap.used
```

becomes:

```text
measurement=jvm.heap.used
tags=application=stream-writer,role=driver
```

```text
app-20260807163931-0000.1.executor.recordsRead
```

becomes:

```text
measurement=executor.recordsRead
tags=application=stream-writer,role=executor,executor_id=1
```

Set this if executor IDs should not be tags:

```properties
spark.metrics.conf.executor.sink.influx.includeExecutorId=false
```

## Driver-Level Custom Metrics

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

Configure Spark to load it on the driver:

```properties
spark.metrics.conf.driver.source.streamWriter.class=com.example.metrics.DriverMetricSource
```

Spark emits:

```text
<spark-app-id>.driver.streamWriter.recordsProcessed
```

The transformer writes measurement `streamWriter.recordsProcessed` with tags `application` and `role=driver`.

## Diagnostic Metric Dump

To inspect raw Spark metric names without an InfluxDB server:

```bash
mvn -pl spark -am -Dtest=SparkRawMetricNameDumpTest -Dsurefire.failIfNoSpecifiedTests=false -DdumpSparkMetricNames=true test
```

The test writes raw metric names to:

```text
spark/target/spark-raw-metric-names.txt
```

This diagnostic uses `sendMetrics=false`, so it does not require InfluxDB.
