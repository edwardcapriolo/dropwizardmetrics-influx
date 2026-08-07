package io.teknek.metricsinflux.spark;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SparkMetricMeasurementTransformerTest {
    @Test
    void driverMetricUsesStableApplicationAndDropsSparkAppId() {
        SparkMetricMeasurementTransformer transformer = new SparkMetricMeasurementTransformer("stream-writer", true);

        Map<String, String> tags = transformer.tags("app-20260807163931-0000.driver.jvm.heap.used");

        assertEquals("jvm.heap.used", transformer.measurementName("app-20260807163931-0000.driver.jvm.heap.used"));
        assertEquals("stream-writer", tags.get("application"));
        assertEquals("driver", tags.get("role"));
        assertFalse(tags.containsKey("executor_id"));
    }

    @Test
    void executorMetricTagsExecutorIdAndKeepsRemainingName() {
        SparkMetricMeasurementTransformer transformer = new SparkMetricMeasurementTransformer("stream-writer", true);

        Map<String, String> tags = transformer.tags("app-20260807163931-0000.1.executor.recordsRead");

        assertEquals("executor.recordsRead", transformer.measurementName("app-20260807163931-0000.1.executor.recordsRead"));
        assertEquals("stream-writer", tags.get("application"));
        assertEquals("executor", tags.get("role"));
        assertEquals("1", tags.get("executor_id"));
    }

    @Test
    void executorIdCanBeOmitted() {
        SparkMetricMeasurementTransformer transformer = new SparkMetricMeasurementTransformer("stream-writer", false);

        Map<String, String> tags = transformer.tags("app-20260807163931-0000.1.jvm.heap.used");

        assertEquals("jvm.heap.used", transformer.measurementName("app-20260807163931-0000.1.jvm.heap.used"));
        assertEquals("executor", tags.get("role"));
        assertFalse(tags.containsKey("executor_id"));
    }

    @Test
    void customDriverMetricKeepsSourceAndMetricName() {
        SparkMetricMeasurementTransformer transformer = new SparkMetricMeasurementTransformer("stream-writer", true);

        Map<String, String> tags = transformer.tags("app-20260807163931-0000.driver.streamWriter.recordsProcessed");

        assertEquals("streamWriter.recordsProcessed",
                transformer.measurementName("app-20260807163931-0000.driver.streamWriter.recordsProcessed"));
        assertEquals("driver", tags.get("role"));
    }

    @Test
    void malformedMetricNameIsLeftAlone() {
        SparkMetricMeasurementTransformer transformer = new SparkMetricMeasurementTransformer("stream-writer", true);

        Map<String, String> tags = transformer.tags("recordsProcessed");

        assertEquals("recordsProcessed", transformer.measurementName("recordsProcessed"));
        assertEquals("stream-writer", tags.get("application"));
        assertFalse(tags.containsKey("role"));
    }
}
