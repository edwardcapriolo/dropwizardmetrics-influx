package io.teknek.metricsinflux.core4;

import com.codahale.metrics.Clock;
import com.codahale.metrics.MetricFilter;
import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.ScheduledReporter;
import io.teknek.metricsinflux.HttpInfluxdbProtocol;
import io.teknek.metricsinflux.InfluxdbProtocol;
import io.teknek.metricsinflux.UdpInfluxdbProtocol;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;
import io.teknek.metricsinflux.measurements.HttpInlinerSender;
import io.teknek.metricsinflux.measurements.Sender;
import io.teknek.metricsinflux.measurements.UdpInlinerSender;
import io.teknek.metricsinflux.misc.HttpDatabaseCreator;
import io.teknek.metricsinflux.misc.Miscellaneous;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class InfluxdbReporter {
    private static final Logger LOGGER = LoggerFactory.getLogger(InfluxdbReporter.class);

    public static Builder forRegistry(MetricRegistry registry) {
        return new Builder(registry);
    }

    public static class Builder {
        private final MetricRegistry registry;
        private Clock clock;
        private TimeUnit rateUnit;
        private TimeUnit durationUnit;
        private MetricFilter filter;
        private boolean autoCreateDB;
        private ScheduledExecutorService executor;
        private InfluxdbProtocol protocol;
        private Map<String, String> tags;
        private List<Supplier<Map<String, String>>> tagProviders;
        private MetricMeasurementTransformer transformer;
        private boolean dumpMetricNames;
        private String dumpMetricNamesFile;
        private Sender sender;

        private Builder(MetricRegistry registry) {
            this.registry = Objects.requireNonNull(registry, "given MetricRegistry cannot be null");
            this.clock = Clock.defaultClock();
            this.rateUnit = TimeUnit.SECONDS;
            this.durationUnit = TimeUnit.MILLISECONDS;
            this.filter = MetricFilter.ALL;
            this.autoCreateDB = true;
            this.protocol = new HttpInfluxdbProtocol();
            this.tags = new HashMap<>();
            this.tagProviders = new java.util.ArrayList<>();
            this.transformer = MetricMeasurementTransformer.NOOP;
            this.dumpMetricNames = false;
            this.dumpMetricNamesFile = null;
            this.sender = null;
        }

        public Builder withClock(Clock clock) {
            this.clock = Objects.requireNonNull(clock, "given Clock cannot be null");
            return this;
        }

        public Builder withAutoCreateDB(boolean autocreate) {
            this.autoCreateDB = autocreate;
            return this;
        }

        public Builder withScheduler(ScheduledExecutorService executor) {
            this.executor = executor;
            return this;
        }

        public Builder convertRatesTo(TimeUnit rateUnit) {
            this.rateUnit = Objects.requireNonNull(rateUnit, "given rateUnit cannot be null");
            return this;
        }

        public Builder convertDurationsTo(TimeUnit durationUnit) {
            this.durationUnit = Objects.requireNonNull(durationUnit, "given durationUnit cannot be null");
            return this;
        }

        public Builder filter(MetricFilter filter) {
            this.filter = Objects.requireNonNull(filter, "given MetricFilter cannot be null");
            return this;
        }

        public Builder protocol(InfluxdbProtocol protocol) {
            this.protocol = Objects.requireNonNull(protocol, "given InfluxdbProtocol cannot be null");
            return this;
        }

        public Builder transformer(MetricMeasurementTransformer transformer) {
            this.transformer = Objects.requireNonNull(transformer, "given MetricMeasurementTransformer cannot be null");
            return this;
        }

        public Builder tag(String tagKey, String tagValue) {
            Miscellaneous.requireNotEmptyParameter(tagKey, "tag");
            Miscellaneous.requireNotEmptyParameter(tagValue, "value");
            tags.put(tagKey, tagValue);
            return this;
        }

        public Builder withDefaultTagProvider(Supplier<Map<String, String>> tagProvider) {
            tagProviders.add(Objects.requireNonNull(tagProvider, "given tagProvider cannot be null"));
            return this;
        }

        public Builder dumpMetricNames(boolean dumpMetricNames) {
            this.dumpMetricNames = dumpMetricNames;
            return this;
        }

        public Builder dumpMetricNamesFile(String dumpMetricNamesFile) {
            this.dumpMetricNamesFile = dumpMetricNamesFile;
            return this;
        }

        public Builder sender(Sender sender) {
            this.sender = Objects.requireNonNull(sender, "given Sender cannot be null");
            return this;
        }

        public ScheduledReporter build() {
            tagProviders.forEach(provider -> {
                try {
                    Map<String, String> providedTags = provider.get();
                    if (providedTags != null) {
                        providedTags.forEach((key, value) -> {
                            try {
                                tag(key, value);
                            } catch (RuntimeException e) {
                                LOGGER.warn("Problem with tag {}={}", key, value, e);
                            }
                        });
                    }
                } catch (RuntimeException e) {
                    LOGGER.warn("Problem with tag provider {}", provider, e);
                }
            });
            Sender sender = this.sender == null ? buildSender() : this.sender;
            if (executor == null) {
                return new MeasurementReporter(sender, registry, filter, rateUnit, durationUnit, clock, tags, transformer,
                        dumpMetricNames, dumpMetricNamesFile);
            }
            return new MeasurementReporter(sender, registry, filter, rateUnit, durationUnit, clock, tags, transformer,
                    executor, dumpMetricNames, dumpMetricNamesFile);
        }

        private Sender buildSender() {
            if (protocol instanceof HttpInfluxdbProtocol httpProtocol) {
                if (autoCreateDB) {
                    HttpDatabaseCreator.run(httpProtocol);
                }
                return new HttpInlinerSender(httpProtocol);
            }
            if (protocol instanceof UdpInfluxdbProtocol udpProtocol) {
                return new UdpInlinerSender(udpProtocol);
            }
            throw new IllegalStateException("unsupported protocol: " + protocol);
        }
    }
}
