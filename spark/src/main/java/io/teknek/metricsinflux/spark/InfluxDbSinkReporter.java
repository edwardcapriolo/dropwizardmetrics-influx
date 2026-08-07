package io.teknek.metricsinflux.spark;

import com.codahale.metrics.MetricRegistry;
import com.codahale.metrics.ScheduledReporter;
import io.teknek.metricsinflux.HttpInfluxdbProtocol;
import io.teknek.metricsinflux.core4.InfluxdbReporter;
import io.teknek.metricsinflux.measurements.Measure;
import io.teknek.metricsinflux.measurements.Sender;
import org.apache.spark.SecurityManager;
import org.apache.spark.SparkConf;
import org.apache.spark.SparkEnv;
import org.apache.spark.metrics.sink.Sink;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

public class InfluxDbSinkReporter implements Sink {
    private static final Logger LOGGER = LoggerFactory.getLogger(InfluxDbSinkReporter.class);

    private static final String KEY_PROTOCOL = "protocol";
    private static final String KEY_HOST = "host";
    private static final String KEY_PORT = "port";
    private static final String KEY_DATABASE = "database";
    private static final String KEY_USER = "user";
    private static final String KEY_PASSWORD = "password";
    private static final String KEY_CONNECT_TIMEOUT = "connectTimeout";
    private static final String KEY_READ_TIMEOUT = "readTimeout";
    private static final String KEY_CA_CERTIFICATE = "caCertificate";
    private static final String KEY_AUTO_CREATE_DB = "autoCreateDB";
    private static final String KEY_APPLICATION = "application";
    private static final String KEY_APP_NAME = "appName";
    private static final String KEY_INCLUDE_EXECUTOR_ID = "includeExecutorId";
    private static final String KEY_DUMP_METRIC_NAMES = "dumpMetricNames";
    private static final String KEY_DUMP_METRIC_NAMES_FILE = "dumpMetricNamesFile";
    private static final String KEY_SEND_METRICS = "sendMetrics";
    private static final String KEY_PUSH_PERIOD = "period";
    private static final String KEY_PUSH_PERIOD_UNIT = "unit";

    private static final String DEFAULT_PROTOCOL = "http";
    private static final int DEFAULT_PORT = 8086;
    private static final int DEFAULT_PUSH_PERIOD = 10;
    private static final TimeUnit DEFAULT_PUSH_PERIOD_UNIT = TimeUnit.SECONDS;

    private final ScheduledReporter reporter;
    private final int pollPeriod;
    private final TimeUnit pollUnit;

    public InfluxDbSinkReporter(Properties properties, MetricRegistry registry) {
        this(properties, registry, null);
    }

    public InfluxDbSinkReporter(Properties properties, MetricRegistry registry, SecurityManager securityManager) {
        Objects.requireNonNull(properties, "given properties cannot be null");
        Objects.requireNonNull(registry, "given MetricRegistry cannot be null");

        String protocol = properties.getProperty(KEY_PROTOCOL, DEFAULT_PROTOCOL);
        String host = required(properties, KEY_HOST);
        int port = integer(properties, KEY_PORT, DEFAULT_PORT);
        String database = required(properties, KEY_DATABASE);
        String user = properties.getProperty(KEY_USER);
        String password = properties.getProperty(KEY_PASSWORD);
        long connectTimeout = longValue(properties, KEY_CONNECT_TIMEOUT, HttpInfluxdbProtocol.DEFAULT_CONNECT_TIMEOUT_SECONDS);
        long readTimeout = longValue(properties, KEY_READ_TIMEOUT, HttpInfluxdbProtocol.DEFAULT_READ_TIMEOUT_SECONDS);
        boolean autoCreateDB = booleanValue(properties, KEY_AUTO_CREATE_DB, true);
        String application = application(properties);
        boolean includeExecutorId = booleanValue(properties, KEY_INCLUDE_EXECUTOR_ID, true);
        boolean dumpMetricNames = booleanValue(properties, KEY_DUMP_METRIC_NAMES, false);
        String dumpMetricNamesFile = properties.getProperty(KEY_DUMP_METRIC_NAMES_FILE);
        boolean sendMetrics = booleanValue(properties, KEY_SEND_METRICS, true);

        pollPeriod = integer(properties, KEY_PUSH_PERIOD, DEFAULT_PUSH_PERIOD);
        pollUnit = timeUnit(properties.getProperty(KEY_PUSH_PERIOD_UNIT), DEFAULT_PUSH_PERIOD_UNIT);
        checkMinimalPollingPeriod(pollUnit, pollPeriod);

        HttpInfluxdbProtocol httpProtocol = new HttpInfluxdbProtocol(protocol, host, port, user, password, database,
                connectTimeout, readTimeout);
        String caCertificate = properties.getProperty(KEY_CA_CERTIFICATE);
        if (caCertificate != null && !caCertificate.isBlank()) {
            httpProtocol = httpProtocol.withCaCertificate(caCertificate);
        }

        InfluxdbReporter.Builder reporterBuilder = InfluxdbReporter.forRegistry(registry)
                .protocol(httpProtocol)
                .withAutoCreateDB(autoCreateDB)
                .transformer(new SparkMetricMeasurementTransformer(application, includeExecutorId))
                .dumpMetricNames(dumpMetricNames)
                .dumpMetricNamesFile(dumpMetricNamesFile)
                .convertRatesTo(TimeUnit.SECONDS)
                .convertDurationsTo(TimeUnit.MILLISECONDS);
        if (!sendMetrics) {
            reporterBuilder.sender(new NoopSender());
        }
        reporter = reporterBuilder.build();
    }

    @Override
    public void start() {
        reporter.start(pollPeriod, pollUnit);
        LOGGER.info("Started Spark InfluxDB metrics sink with period={} unit={}", pollPeriod, pollUnit);
    }

    @Override
    public void stop() {
        reporter.stop();
        LOGGER.info("Stopped Spark InfluxDB metrics sink");
    }

    @Override
    public void report() {
        reporter.report();
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " is required");
        }
        return value;
    }

    private static int integer(Properties properties, String key, int defaultValue) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Integer.parseInt(value);
    }

    private static long longValue(Properties properties, String key, long defaultValue) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Long.parseLong(value);
    }

    private static boolean booleanValue(Properties properties, String key, boolean defaultValue) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return Boolean.parseBoolean(value);
    }

    private static String application(Properties properties) {
        String application = firstNonBlank(properties.getProperty(KEY_APPLICATION), properties.getProperty(KEY_APP_NAME));
        if (application != null) {
            return application;
        }

        SparkConf conf = Optional.ofNullable(SparkEnv.get()).map(SparkEnv::conf).orElseGet(() -> new SparkConf(true));
        return firstNonBlank(conf.getOption("spark.metrics.namespace").getOrElse(() -> null),
                conf.getOption("spark.app.name").getOrElse(() -> null),
                conf.getOption("spark.app.id").getOrElse(() -> null));
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static TimeUnit timeUnit(String value, TimeUnit defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return TimeUnit.valueOf(value.toUpperCase(Locale.ROOT));
    }

    private static void checkMinimalPollingPeriod(TimeUnit pollUnit, int pollPeriod) {
        if (TimeUnit.SECONDS.convert(pollPeriod, pollUnit) < 1) {
            throw new IllegalArgumentException("Polling period " + pollPeriod + " " + pollUnit
                    + " below minimal polling period");
        }
    }

    private static final class NoopSender implements Sender {
        @Override
        public void flush() {
        }

        @Override
        public void send(Measure measure) {
        }

        @Override
        public void send(Collection<Measure> measures) {
        }

        @Override
        public void close() {
        }
    }
}
