package io.teknek.metricsinflux.measurements;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.Test;

class QueueableSenderTest {

    @Test
    void failedBatchFallsBackToSinglesAndRetriesAfterBlacklistTtl() {
        long[] now = {0};
        FailingSender sender = new FailingSender(2, 100, () -> now[0]);
        Measure good = new Measure("good", 1);
        Measure bad = new Measure("bad", 1);

        sender.send(good);
        sender.send(bad);
        sender.flush();

        assertEquals(List.of(List.of("good", "bad"), List.of("good"), List.of("bad")), sender.calls);

        sender.send(bad);
        sender.flush();
        assertEquals(3, sender.calls.size(), "blacklisted metrics are skipped");

        now[0] = 101;
        sender.send(bad);
        sender.flush();
        assertEquals(List.of("bad"), sender.calls.get(4));
        assertEquals(5, sender.calls.size(), "a failed metric is blacklisted again after retry");
    }

    private static class FailingSender extends QueueableSender {
        private final List<List<String>> calls = new ArrayList<>();

        private FailingSender(int queueSize, long ttl, java.util.function.LongSupplier clock) {
            super(queueSize, ttl, clock);
        }

        @Override
        protected boolean doSend(Collection<Measure> measures) {
            List<String> names = measures.stream().map(Measure::getName).toList();
            calls.add(names);
            return !names.contains("bad");
        }
    }
}
