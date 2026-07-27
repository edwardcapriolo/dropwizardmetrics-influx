package io.teknek.metricsinflux;

import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.collection.IsMapContaining.hasEntry;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.MatcherAssert.assertThat;

import io.dropwizard.metrics5.MetricRegistry;
import io.dropwizard.metrics5.ScheduledReporter;

import io.teknek.metricsinflux.InfluxdbReporter.Builder;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;

public class InfluxdbReporterBuilderTest {
	private final MetricRegistry registry = new MetricRegistry();

	@Test
	public void builder_api_with_default_values() {
		ScheduledReporter reporter = InfluxdbReporter.forRegistry(registry).build();

		assertThat(reporter, notNullValue());
	}

	@Test
	public void check_defaults_from_builder() {
		Builder builder = InfluxdbReporter.forRegistry(registry);

		assertThat(builder, notNullValue());

		// Check protocols defaults
		assertThat(builder.protocol, instanceOf(HttpInfluxdbProtocol.class));

		HttpInfluxdbProtocol httpProtocol = (HttpInfluxdbProtocol) builder.protocol;
		assertThat(httpProtocol.host, is(HttpInfluxdbProtocol.DEFAULT_HOST));
		assertThat(httpProtocol.port, is(HttpInfluxdbProtocol.DEFAULT_PORT));
		assertThat(httpProtocol.database, is(HttpInfluxdbProtocol.DEFAULT_DATABASE));
		assertFalse(httpProtocol.secured);

		// other defaults
		assertThat(builder.influxdbVersion, is(InfluxdbReporter.InfluxdbCompatibilityVersions.LATEST));
		assertThat(builder.transformer, is(MetricMeasurementTransformer.NOOP));
	}

	@Test
	public void builder_api_with_compatibility_v08() {
		ScheduledReporter reporter = 
				InfluxdbReporter
				.forRegistry(registry)
				.protocol(new HttpInfluxdbProtocol("127.0.0.1", 8086, "u0", "u0PWD", "test"))
				.v08()
				.build();

		assertThat(reporter, notNullValue());
	}

	@Test
	public void builder_api_with_protocol() {
		ScheduledReporter reporter = 
				InfluxdbReporter
				.forRegistry(registry)
				.protocol(new HttpInfluxdbProtocol())
				.build();

		assertThat(reporter, notNullValue());
	}

	@Test
	public void http_protocol_with_ca_certificate_preserves_configuration() {
		HttpInfluxdbProtocol protocol = new HttpInfluxdbProtocol("https", "influxdb", 8181, "user", "token", "recommend")
				.withCaCertificate("/tls/ca.crt");

		assertThat(protocol.scheme, is("https"));
		assertThat(protocol.host, is("influxdb"));
		assertThat(protocol.port, is(8181));
		assertThat(protocol.user, is("user"));
		assertThat(protocol.password, is("token"));
		assertThat(protocol.database, is("recommend"));
		assertThat(protocol.caCertificatePath, is("/tls/ca.crt"));
	}

	@Test
	public void builder_api_with_tranformer() {
		MetricMeasurementTransformer mmt = new MetricMeasurementTransformer() {
			@Override
			public Map<String, String> tags(String metricName) {
				return null;
			}

			@Override
			public String measurementName(String metricName) {
				return null;
			}
		};

		Builder builder = 
				InfluxdbReporter
				.forRegistry(registry)
				.transformer(mmt);

		assertThat(builder.transformer, notNullValue());
		assertThat(builder.transformer, is(mmt));
	}

	@Test
	public void builder_api_with_tags() {
		String tagKey = "tag-name";
		String tagValue = "tag-value";

		Builder builder = InfluxdbReporter
				.forRegistry(registry)
				.tag(tagKey, tagValue)
				.protocol(new HttpInfluxdbProtocol());

		assertThat(builder.tags, notNullValue());
		assertThat(builder.tags, hasEntry(tagKey, tagValue));

		ScheduledReporter reporter = builder.build();
		assertThat(reporter, notNullValue());
	}

	@Test
	public void builder_api_with_default_tag_provider() {
		AtomicInteger calls = new AtomicInteger();

		Builder builder = InfluxdbReporter
				.forRegistry(registry)
				.withAutoCreateDB(false)
				.withDefaultTagProvider(() -> {
					calls.incrementAndGet();
					return Map.of("cluster", "tuna", "zone", "us-central1-a");
				})
				.protocol(new HttpInfluxdbProtocol());

		ScheduledReporter reporter = builder.build();

		assertThat(reporter, notNullValue());
		assertThat(calls.get(), is(1));
		assertThat(builder.tags, hasEntry("cluster", "tuna"));
		assertThat(builder.tags, hasEntry("zone", "us-central1-a"));
	}

	@Test
	public void builder_api_with_tags_checksNullKey() {
		String tagValue = "tag-value";

		assertThrows(NullPointerException.class, () -> InfluxdbReporter
				.forRegistry(registry)
				.tag(null, tagValue));
	}

	@Test
	public void builder_api_with_tags_checksNullValue() {
		String tagKey = "tag-name";

		assertThrows(NullPointerException.class, () -> InfluxdbReporter
				.forRegistry(registry)
				.tag(tagKey, null));
	}

	@Test
	public void builder_api_with_tags_checksEmptyKey() {
		String tagValue = "tag-value";

		assertThrows(IllegalArgumentException.class, () -> InfluxdbReporter
				.forRegistry(registry)
				.tag("", tagValue));
	}

	@Test
	public void builder_api_with_tags_checksEmptyValue() {
		String tagKey = "tag-name";

		assertThrows(IllegalArgumentException.class, () -> InfluxdbReporter
				.forRegistry(registry)
				.tag(tagKey, ""));
	}
}
