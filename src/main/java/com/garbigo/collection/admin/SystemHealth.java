package com.garbigo.collection.admin;

import java.time.Instant;
import java.util.List;

/**
 * One look at the platform. status is UP, REACHABLE (answered, but not with a clean health reply, usually because
 * its health page needs a sign in), DOWN or UNKNOWN. latencyMs is how long the check took.
 */
public record SystemHealth(String overall, List<Check> checks, Data data, Instant generatedAt) {

    public record Check(String key, String label, String kind, String status, long latencyMs, String detail) {
    }

    /** Sizes of the data this service owns. */
    public record Data(long collectionRequests, long sewageRequests, long complaints, long ratings,
                       long cachedUsers, long auditEntries) {
    }
}
