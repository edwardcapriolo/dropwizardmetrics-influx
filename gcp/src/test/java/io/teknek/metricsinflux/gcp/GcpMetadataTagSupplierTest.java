package io.teknek.metricsinflux.gcp;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GcpMetadataTagSupplierTest {

	@Test
	void suppliesGoogleCloudAndGkeTagsWithoutTransformingValues() {
		GcpMetadataTagSupplier supplier = new GcpMetadataTagSupplier(new FixedMetadataReader());

		Map<String, String> tags = supplier.get();

		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_PROJECT_ID, "hnp-gcp-std-app-npdata-int"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_NUMERIC_PROJECT_ID, "123"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GCP_ZONE, "projects/123/zones/us-central1-a"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GCE_INSTANCE_ID, "987654321"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GCE_INSTANCE_HOSTNAME, "gke-node-1.c.project.internal"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_NAME, "cluster-xyz"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_LOCATION, "us-central1"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_UID, "cluster-uid-123"));
	}

	@Test
	void omitsMissingBlankNewlineAndFailingMetadataValues() {
		GcpMetadataTagSupplier supplier = new GcpMetadataTagSupplier(new GcpMetadataTagSupplier.MetadataReader() {
			@Override public String projectId() { return null; }
			@Override public String numericProjectId() { return "123"; }
			@Override public String zone() { return ""; }
			@Override public String instanceId() { return "line\nbreak"; }
			@Override public String instanceHostname() { return "gke-node-1.c.project.internal"; }
			@Override public String clusterName() { throw new IllegalStateException("metadata unavailable"); }
			@Override public String clusterLocation() { return "us-central1"; }
			@Override public String clusterUid() { return "  "; }
		});

		Map<String, String> tags = supplier.get();

		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_NUMERIC_PROJECT_ID, "123"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GCE_INSTANCE_HOSTNAME, "gke-node-1.c.project.internal"));
		assertThat(tags, hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_LOCATION, "us-central1"));
		assertThat(tags, not(hasEntry(GcpMetadataTagSupplier.TAG_PROJECT_ID, null)));
		assertThat(tags, not(hasEntry(GcpMetadataTagSupplier.TAG_GCP_ZONE, "")));
		assertThat(tags, not(hasEntry(GcpMetadataTagSupplier.TAG_GCE_INSTANCE_ID, "line\nbreak")));
		assertThat(tags, not(hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_NAME, "metadata unavailable")));
		assertThat(tags, not(hasEntry(GcpMetadataTagSupplier.TAG_GKE_CLUSTER_UID, "  ")));
	}

	@Test
	void returnedTagsAreImmutable() {
		GcpMetadataTagSupplier supplier = new GcpMetadataTagSupplier(new FixedMetadataReader());

		Map<String, String> tags = supplier.get();

		assertThrows(UnsupportedOperationException.class, () -> tags.put("new", "tag"));
	}

	private static final class FixedMetadataReader implements GcpMetadataTagSupplier.MetadataReader {
		@Override public String projectId() { return "hnp-gcp-std-app-npdata-int"; }
		@Override public String numericProjectId() { return "123"; }
		@Override public String zone() { return "projects/123/zones/us-central1-a"; }
		@Override public String instanceId() { return "987654321"; }
		@Override public String instanceHostname() { return "gke-node-1.c.project.internal"; }
		@Override public String clusterName() { return "cluster-xyz"; }
		@Override public String clusterLocation() { return "us-central1"; }
		@Override public String clusterUid() { return "cluster-uid-123"; }
	}
}
