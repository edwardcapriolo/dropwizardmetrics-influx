package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.MetricName;

final class TaggedNames {
    private TaggedNames() {
    }

    static MetricName area(String area, String statistic) {
        return MetricName.build("").tagged("area", area, "statistic", statistic);
    }

    static MetricName pool(String pool, String statistic) {
        return MetricName.build("").tagged("pool", pool, "statistic", statistic);
    }

    static MetricName collector(String collector, String statistic) {
        return MetricName.build("").tagged("collector", collector, "statistic", statistic);
    }

    static MetricName statistic(String statistic) {
        return MetricName.build("").tagged("statistic", statistic);
    }

    static MetricName state(String state) {
        return MetricName.build("").tagged("state", state, "statistic", "count");
    }
}
