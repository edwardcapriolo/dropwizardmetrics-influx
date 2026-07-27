package io.teknek.metricsinflux.gcp;

import com.google.cloud.MetadataConfig;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/** Supplies low-cardinality Google Cloud and GKE metadata as InfluxDB default tags. */
public final class GcpMetadataTagSupplier implements Supplier<Map<String, String>> {

	public static final String TAG_PROJECT_ID = "project_id";
	public static final String TAG_NUMERIC_PROJECT_ID = "numeric_project_id";
	public static final String TAG_GCP_ZONE = "gcp_zone";
	public static final String TAG_GCE_INSTANCE_ID = "gce_instance_id";
	public static final String TAG_GCE_INSTANCE_HOSTNAME = "gce_instance_hostname";
	public static final String TAG_GKE_CLUSTER_NAME = "gke_cluster_name";
	public static final String TAG_GKE_CLUSTER_LOCATION = "gke_cluster_location";
	public static final String TAG_GKE_CLUSTER_UID = "gke_cluster_uid";

	private final MetadataReader metadataReader;

	public GcpMetadataTagSupplier() {
		this(new MetadataConfigReader());
	}

	GcpMetadataTagSupplier(MetadataReader metadataReader) {
		this.metadataReader = Objects.requireNonNull(metadataReader, "metadataReader cannot be null");
	}

	@Override
	public Map<String, String> get() {
		Map<String, String> tags = new LinkedHashMap<>();
		putIfUsable(tags, TAG_PROJECT_ID, metadataReader::projectId);
		putIfUsable(tags, TAG_NUMERIC_PROJECT_ID, metadataReader::numericProjectId);
		putIfUsable(tags, TAG_GCP_ZONE, metadataReader::zone);
		putIfUsable(tags, TAG_GCE_INSTANCE_ID, metadataReader::instanceId);
		putIfUsable(tags, TAG_GCE_INSTANCE_HOSTNAME, metadataReader::instanceHostname);
		putIfUsable(tags, TAG_GKE_CLUSTER_NAME, metadataReader::clusterName);
		putIfUsable(tags, TAG_GKE_CLUSTER_LOCATION, metadataReader::clusterLocation);
		putIfUsable(tags, TAG_GKE_CLUSTER_UID, metadataReader::clusterUid);
		return Collections.unmodifiableMap(tags);
	}

	private static void putIfUsable(Map<String, String> tags, String key, Supplier<String> valueSupplier) {
		try {
			String value = valueSupplier.get();
			if (isUsableTagValue(value)) {
				tags.put(key, value);
			}
		} catch (RuntimeException ignored) {
			// Metadata endpoints are environment-specific; missing metadata MUST NOT prevent reporting startup.
		}
	}

	private static boolean isUsableTagValue(String value) {
		return value != null && !value.isBlank() && !value.contains("\n") && !value.contains("\r");
	}

	interface MetadataReader {
		String projectId();
		String numericProjectId();
		String zone();
		String instanceId();
		String instanceHostname();
		String clusterName();
		String clusterLocation();
		String clusterUid();
	}

	private static final class MetadataConfigReader implements MetadataReader {
		@Override
		public String projectId() {
			return MetadataConfig.getProjectId();
		}

		@Override
		public String numericProjectId() {
			return MetadataConfig.getAttribute("project/numeric-project-id");
		}

		@Override
		public String zone() {
			return MetadataConfig.getZone();
		}

		@Override
		public String instanceId() {
			return MetadataConfig.getInstanceId();
		}

		@Override
		public String instanceHostname() {
			return MetadataConfig.getAttribute("instance/hostname");
		}

		@Override
		public String clusterName() {
			return MetadataConfig.getClusterName();
		}

		@Override
		public String clusterLocation() {
			return MetadataConfig.getAttribute("instance/attributes/cluster-location");
		}

		@Override
		public String clusterUid() {
			return MetadataConfig.getAttribute("instance/attributes/cluster-uid");
		}
	}
}
