package io.teknek.metricsinflux.measurements;

import io.dropwizard.metrics5.*;
import io.teknek.metricsinflux.SortedMaps;
import io.teknek.metricsinflux.api.measurements.MetricMeasurementTransformer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static io.teknek.metricsinflux.SortedMaps.singleton;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

public class MeasurementReporterWithBaseTagsTest {
	private ListInlinerSender sender = new ListInlinerSender(100);
	private MetricRegistry registry = new MetricRegistry();

	@Test
	public void generatedMeasurementContainsBaseTags() {
		String serverKey = "server";
		String serverName = "icare";
		Map<String, String> baseTags = new HashMap<>();
		baseTags.put(serverKey, serverName);

		MeasurementReporter reporter = new MeasurementReporter(sender, registry, null, TimeUnit.SECONDS, TimeUnit.MILLISECONDS, Clock.defaultClock(), baseTags, MetricMeasurementTransformer.NOOP);
		assertThat(sender.getFrames().size(), is(0));

		// Let's test with one counter
		String counterName = "c";
		Counter c = registry.counter(counterName);
		c.inc();
		reporter.report(SortedMaps.<MetricName, Gauge<?>>empty(), singleton(MetricName.build(counterName), c), SortedMaps.<MetricName, Histogram>empty(), SortedMaps.<MetricName, Meter>empty(), SortedMaps.<MetricName, Timer>empty());
		assertThat(sender.getFrames().size(), is(1));
		assertThat(sender.getFrames().get(0), startsWith(counterName));
		assertThat(sender.getFrames().get(0), containsString("count=1i"));
		assertThat(sender.getFrames().get(0), containsString("server=icare"));
		assertThat(sender.getFrames().get(0), startsWith(String.format("%s,%s=%s", counterName, serverKey, serverName)));

		reporter.close();
	}

	@Test
	public void nativeMetricNameTagsOverrideTransformerAndBaseTags() {
		Map<String, String> baseTags = new HashMap<>();
		baseTags.put("base_only", "base");
		baseTags.put("source", "base");
		MetricMeasurementTransformer transformer = new MetricMeasurementTransformer() {
			@Override
			public Map<String, String> tags(String metricName) {
				Map<String, String> tags = new HashMap<>();
				tags.put("derived", "from_name");
				tags.put("source", "transformer");
				return tags;
			}

			@Override
			public String measurementName(String metricName) {
				return metricName;
			}
		};
		MeasurementReporter reporter = new MeasurementReporter(sender, registry, null, TimeUnit.SECONDS, TimeUnit.MILLISECONDS, Clock.defaultClock(), baseTags, transformer);
		Counter counter = registry.counter("requests");
		counter.inc();

		reporter.report(SortedMaps.<MetricName, Gauge<?>>empty(), singleton(MetricName.build("requests").tagged("native_only", "native", "source", "native"), counter), SortedMaps.<MetricName, Histogram>empty(), SortedMaps.<MetricName, Meter>empty(), SortedMaps.<MetricName, Timer>empty());

		assertThat(sender.getFrames().size(), is(1));
		assertThat(sender.getFrames().get(0), startsWith("requests,base_only=base,derived=from_name,native_only=native,source=native"));
		assertThat(sender.getFrames().get(0), containsString("count=1i"));
		assertThat(sender.getFrames().get(0), not(containsString("source=base")));
		assertThat(sender.getFrames().get(0), not(containsString("source=transformer")));

		reporter.close();
	}
}
