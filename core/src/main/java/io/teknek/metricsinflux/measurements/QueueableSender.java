package io.teknek.metricsinflux.measurements;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.teknek.metricsinflux.misc.BoundedFIFO;

public class QueueableSender extends AbstractSender {
	private static final Logger LOGGER = LoggerFactory.getLogger(QueueableSender.class);
	private final Collection<Measure> measures;
	private final long blacklistTtlMillis;
	private final LongSupplier clock;
	private final Map<String, Long> blacklist = new HashMap<>();
	private int queueSize;

	protected QueueableSender(int queueSize) {
		this(queueSize, 0, System::currentTimeMillis);
	}

	protected QueueableSender(int queueSize, long blacklistTtlMillis, LongSupplier clock) {
		this.queueSize = queueSize;
		measures = new BoundedFIFO<>(queueSize);
		this.blacklistTtlMillis = blacklistTtlMillis;
		this.clock = clock;
	}

	@Override
	public void flush() {
		if (sendWithFallback(measures)) {
			measures.clear();
		}
	}

	@Override
	public void send(Measure m) {
		if (m == null) {
			return;     // NOOP for null measures
		}
		if (measures.size() == queueSize) {
			// we have already reached the maximumn number of measure that can be sent in one shot
			// let's send them before adding a new one
			if (sendWithFallback(measures)) {
				measures.clear();
			}
		}
		measures.add(m);
	}

	private boolean sendWithFallback(Collection<Measure> measuresToSend) {
		Collection<Measure> activeMeasures = measuresToSend.stream()
				.filter(measure -> !isBlacklisted(measure))
				.collect(Collectors.toList());
		if (activeMeasures.isEmpty()) {
			return true;
		}
		if (doSend(activeMeasures)) {
			return true;
		}

		for (Measure measure : activeMeasures) {
			if (!doSend(java.util.Collections.singleton(measure))) {
				blacklist(measure);
			}
		}
		return true;
	}

	private boolean isBlacklisted(Measure measure) {
		Long expiresAt = blacklist.get(metricKey(measure));
		if (expiresAt == null) {
			return false;
		}
		if (expiresAt <= clock.getAsLong()) {
			blacklist.remove(metricKey(measure));
			return false;
		}
		return true;
	}

	private void blacklist(Measure measure) {
		blacklist.put(metricKey(measure), clock.getAsLong() + blacklistTtlMillis);
		LOGGER.error("Failed to send metric {} and blacklisted it for {} ms", metricKey(measure), blacklistTtlMillis);
	}

	private String metricKey(Measure measure) {
		return measure.getName() + measure.getTags() + measure.getValues().keySet();
	}

	/**
	 * Realizes the action to send the measures
	 * @param measuresToSend the collection of measure to be sent
	 * @return true if the measures have been sent and can be discarded, false otherwise
	 */
	protected boolean doSend(Collection<Measure> measuresToSend) {
		return true;
	}

	@Override
	public void close() throws IOException {
		measures.clear();
	}
}
