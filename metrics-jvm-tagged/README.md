# Tagged JVM Metrics

This module provides JVM metric sets for Dropwizard Metrics 5 that use
`MetricName` tags for dimensions such as memory pools, garbage collectors, and
thread states.

## Why This Exists

The standard JVM metric sets encode dimensions into dotted metric names:

```text
jvm.memory.pools.G1-Eden-Space.used
jvm.memory.pools.G1-Old-Gen.used
jvm.gc.G1-Young-Generation.count
```

That model works reasonably well for hierarchical systems such as Graphite,
but it is a poor fit for InfluxDB. InfluxDB uses the measurement name as the
series/table identity and uses tags for dimensions. With dotted JVM names,
every memory pool and every statistic becomes a separate measurement. A JVM
can therefore create thousands of small InfluxDB tables, often with only one
field each. This increases series/table cardinality, metadata overhead, query
cost, and dashboard latency.

Dropwizard Metrics 5 supports tagged `MetricName` values. Dropwizard Metrics 4
does not have a native tag model, so this module targets Metrics 5.

## Tagged Schema

The tagged metric sets use stable measurement names and put changing JVM
dimensions in tags:

```text
jvm.memory,area=pool,pool=G1-Eden-Space,statistic=used
jvm.gc,collector=G1-Young-Generation,statistic=count
jvm.buffers,pool=direct,statistic=used
jvm.threads,state=runnable,statistic=count
jvm.fd,statistic=used
```

This results in a small, stable set of measurements:

| Measurement | Dimensions |
| --- | --- |
| `jvm.memory` | `area`, `pool`, `statistic` |
| `jvm.gc` | `collector`, `statistic` |
| `jvm.buffers` | `pool`, `statistic` |
| `jvm.threads` | `state`, `statistic` |
| `jvm.fd` | `statistic` |

Pool and collector names are preserved as tag values, including spaces and
quotes. The Influx line-protocol serializer is responsible for escaping them.

## Registration

Registration uses the normal Dropwizard Metrics 5 API. Only the metric-set
classes change:

```java
import io.dropwizard.metrics5.MetricName;
import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.jvm.tagged.BufferPoolMetricSet;
import io.dropwizard.metrics5.jvm.tagged.FileDescriptorMetricSet;
import io.dropwizard.metrics5.jvm.tagged.GarbageCollectorMetricSet;
import io.dropwizard.metrics5.jvm.tagged.MemoryUsageGaugeSet;
import io.dropwizard.metrics5.jvm.tagged.ThreadStatesGaugeSet;

import java.lang.management.ManagementFactory;

MetricRegistry registry = new MetricRegistry();
registry.registerAll(MetricName.build("jvm.memory"), new MemoryUsageGaugeSet());
registry.registerAll(MetricName.build("jvm.gc"), new GarbageCollectorMetricSet());
registry.registerAll(MetricName.build("jvm.threads"), new ThreadStatesGaugeSet());
registry.registerAll(MetricName.build("jvm.buffers"),
        new BufferPoolMetricSet(ManagementFactory.getPlatformMBeanServer()));
registry.registerAll(MetricName.build("jvm.fd"), new FileDescriptorMetricSet());
```

The existing Influx reporter already reads `MetricName.getTags()`, so no
reporter-side name parsing is required.

## Supported Metrics

- Memory areas: heap, non-heap, and total.
- Memory pools: used, committed, max, init, usage, and used-after-gc when available.
- Garbage collectors: collection count and collection time.
- Buffer pools: count, used, and capacity.
- Threads: total, daemon, peak, total started, and counts by thread state.
- File descriptors: used, total, and usage ratio on Unix platforms.

## Console Diagnostics

Print all registered tagged JVM values once per second for 30 seconds:

```bash
mvn -pl metrics-jvm-tagged \
  -Dtest=TaggedJvmConsoleTest \
  -DconsoleTaggedJvmMetrics=true \
  -DconsoleTaggedJvmMetrics.seconds=30 \
  -Pgc-g1 test
```

The output includes lines such as:

```text
jvm.fd tags={statistic=total} value=524288
jvm.fd tags={statistic=used} value=46
jvm.memory tags={pool=G1 Eden Space, statistic=used} value=41943040
jvm.gc tags={collector=G1 Young Generation, statistic=count} value=0
```

To print only the registered names and tags:

```bash
mvn -pl metrics-jvm-tagged \
  -Dtest=TaggedJvmMetricDumpTest \
  -DdumpTaggedJvmMetrics=true \
  -Pgc-g1 test
```

## Garbage Collector Tests

The module includes Surefire profiles that run the JVM discovery tests with
different collectors:

```bash
mvn -pl metrics-jvm-tagged -Pgc-g1 test
mvn -pl metrics-jvm-tagged -Pgc-parallel test
mvn -pl metrics-jvm-tagged -Pgc-z test
```

The tests verify that collector and memory-pool metrics are discovered and
that their dimensions are tags rather than dotted metric-name components.

## Platform Notes

File-descriptor metrics use `UnixOperatingSystemMXBean`. On Unix platforms the
module reports open and maximum descriptor counts. On unsupported platforms,
the ratio is unavailable and the raw gauges return `-1`.
