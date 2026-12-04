package com.garbigo.collection.admin;

import java.time.Instant;
import java.util.List;

/**
 * A snapshot of the field right now, for the admin live map: who is out there, what they are doing and which jobs
 * still need a person. Locations come from auth-service, so locationsAvailable is false when it could not be reached.
 */
public record LiveOps(
        Summary summary,
        List<CollectorPoint> collectors,
        List<JobPoint> jobs,
        boolean locationsAvailable,
        Instant generatedAt) {

    public record Summary(
            long collectorsOnline,
            long collectorsBusy,
            long collectorsIdle,
            long jobsWaiting,
            long jobsActive,
            long jobsLate,
            long jobsWithoutPosition) {
    }

    /** A collector who shared a position in the last two hours. */
    public record CollectorPoint(
            String id,
            String name,
            double latitude,
            double longitude,
            long ageSeconds,
            boolean busy,
            int activeJobs) {
    }

    /** An open job. type is PICKUP or SEPTIC. latitude and longitude are null when the request has no position. */
    public record JobPoint(
            String id,
            String type,
            String status,
            Double latitude,
            Double longitude,
            String address,
            String city,
            String clientName,
            String collectorId,
            String collectorName,
            String detail,
            Instant createdAt,
            Instant scheduledAt,
            long waitingMinutes,
            boolean late) {
    }
}
