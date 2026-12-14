package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.RatioGauge;

import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;

/** A gauge for the ratio of used to total file descriptors. */
public class FileDescriptorRatioGauge extends RatioGauge {
    private final OperatingSystemMXBean operatingSystem;

    public FileDescriptorRatioGauge() {
        this(ManagementFactory.getOperatingSystemMXBean());
    }

    public FileDescriptorRatioGauge(OperatingSystemMXBean operatingSystem) {
        this.operatingSystem = operatingSystem;
    }

    @Override
    protected Ratio getRatio() {
        if (operatingSystem instanceof com.sun.management.UnixOperatingSystemMXBean unix) {
            return Ratio.of(unix.getOpenFileDescriptorCount(), unix.getMaxFileDescriptorCount());
        }
        return Ratio.of(Double.NaN, Double.NaN);
    }
}
