package io.dropwizard.metrics5.jvm.tagged;

import io.dropwizard.metrics5.Gauge;

import javax.management.JMException;
import javax.management.MBeanServer;
import javax.management.ObjectName;

final class JmxAttributeGauge implements Gauge<Object> {
    private final MBeanServer server;
    private final ObjectName objectName;
    private final String attribute;

    JmxAttributeGauge(MBeanServer server, ObjectName objectName, String attribute) {
        this.server = server;
        this.objectName = objectName;
        this.attribute = attribute;
    }

    @Override
    public Object getValue() {
        try {
            return server.getAttribute(objectName, attribute);
        } catch (JMException e) {
            throw new IllegalStateException("Could not read JMX attribute " + attribute, e);
        }
    }
}
