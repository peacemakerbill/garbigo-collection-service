package com.garbigo.collection.admin;

import com.garbigo.collection.client.AuthServiceClient;
import com.garbigo.collection.client.LiveLocationPoint;
import com.garbigo.collection.model.CollectionRequest;
import com.garbigo.collection.model.CollectionStatus;
import com.garbigo.collection.model.Location;
import com.garbigo.collection.model.SewageRequest;
import com.garbigo.collection.model.UserSummary;
import com.garbigo.collection.service.UserSummaryService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds the live operations snapshot. Reads open jobs from this database and positions from auth-service. */
@Service
@RequiredArgsConstructor
public class LiveOpsService {

    private static final Logger log = LoggerFactory.getLogger(LiveOpsService.class);
    private static final long LATE_AFTER_MINUTES = 30;
    private static final String COLLECTOR_ROLE = "COLLECTOR";

    private static final List<CollectionStatus> OPEN = List.of(
            CollectionStatus.PENDING, CollectionStatus.ASSIGNED, CollectionStatus.ACCEPTED, CollectionStatus.IN_PROGRESS);
    private static final Set<CollectionStatus> TAKEN = Set.of(
            CollectionStatus.ASSIGNED, CollectionStatus.ACCEPTED, CollectionStatus.IN_PROGRESS);

    private final MongoTemplate mongoTemplate;
    private final AuthServiceClient authServiceClient;
    private final UserSummaryService userSummaryService;

    public LiveOps snapshot() {
        Instant now = Instant.now();
        List<RawJob> raw = openJobs();

        Set<String> ids = new HashSet<>();
        for (RawJob job : raw) {
            addIfPresent(ids, job.clientId());
            addIfPresent(ids, job.collectorId());
        }

        List<LiveLocationPoint> points = new ArrayList<>();
        boolean available = true;
        try {
            List<LiveLocationPoint> fetched = authServiceClient.getAllLiveLocations();
            if (fetched != null) {
                points.addAll(fetched);
            }
        } catch (RuntimeException e) {
            available = false;
            log.warn("Live locations unavailable: {}", e.getMessage());
        }
        for (LiveLocationPoint point : points) {
            addIfPresent(ids, point.userId());
        }
        Map<String, UserSummary> users = userSummaryService.findAllByIds(ids);

        Map<String, Integer> jobsByCollector = new HashMap<>();
        for (RawJob job : raw) {
            if (job.collectorId() != null && TAKEN.contains(job.status())) {
                jobsByCollector.merge(job.collectorId(), 1, Integer::sum);
            }
        }

        List<LiveOps.JobPoint> jobs = new ArrayList<>();
        long waiting = 0;
        long active = 0;
        long late = 0;
        long withoutPosition = 0;
        for (RawJob job : raw) {
            long minutes = job.createdAt() == null ? 0 : Math.max(0, Duration.between(job.createdAt(), now).toMinutes());
            boolean isLate = isLate(job, now);
            if (job.status() == CollectionStatus.PENDING) {
                waiting++;
            } else {
                active++;
            }
            if (isLate) {
                late++;
            }
            if (job.latitude() == null || job.longitude() == null) {
                withoutPosition++;
            }
            jobs.add(new LiveOps.JobPoint(job.id(), job.sewage() ? "SEPTIC" : "PICKUP", job.status().name(),
                    job.latitude(), job.longitude(), job.address(), job.city(),
                    nameOf(users, job.clientId()), job.collectorId(), nameOf(users, job.collectorId()),
                    job.detail(), job.createdAt(), job.scheduledAt(), minutes, isLate));
        }
        jobs.sort(Comparator.comparing(LiveOps.JobPoint::late).reversed()
                .thenComparing(Comparator.comparingLong(LiveOps.JobPoint::waitingMinutes).reversed()));

        List<LiveOps.CollectorPoint> collectors = new ArrayList<>();
        long busy = 0;
        for (LiveLocationPoint point : points) {
            UserSummary user = users.get(point.userId());
            // Only collectors belong on this map. An unknown user is kept, because the mirror may not know it yet.
            if (user != null && user.getRole() != null && !COLLECTOR_ROLE.equalsIgnoreCase(user.getRole())) {
                continue;
            }
            int count = jobsByCollector.getOrDefault(point.userId(), 0);
            boolean isBusy = count > 0;
            if (isBusy) {
                busy++;
            }
            collectors.add(new LiveOps.CollectorPoint(point.userId(), nameOf(users, point.userId()),
                    point.latitude(), point.longitude(), point.ageSeconds(), isBusy, count));
        }
        collectors.sort(Comparator.comparingLong(LiveOps.CollectorPoint::ageSeconds));

        LiveOps.Summary summary = new LiveOps.Summary(collectors.size(), busy, collectors.size() - busy,
                waiting, active, late, withoutPosition);
        return new LiveOps(summary, collectors, jobs, available, now);
    }

    private List<RawJob> openJobs() {
        List<RawJob> jobs = new ArrayList<>();
        Query query = new Query(Criteria.where("status").in(OPEN));
        for (CollectionRequest r : mongoTemplate.find(query, CollectionRequest.class)) {
            Location l = r.getLocation();
            jobs.add(new RawJob(r.getId(), false, r.getStatus(), r.getClientId(), r.getCollectorId(),
                    l == null ? null : l.getLatitude(), l == null ? null : l.getLongitude(),
                    l == null ? null : l.getAddress(), l == null ? null : l.getCity(),
                    r.getWasteType() == null ? null : r.getWasteType().name(), r.getCreatedAt(), r.getScheduledAt()));
        }
        for (SewageRequest r : mongoTemplate.find(query, SewageRequest.class)) {
            Location l = r.getLocation();
            jobs.add(new RawJob(r.getId(), true, r.getStatus(), r.getClientId(), r.getCollectorId(),
                    l == null ? null : l.getLatitude(), l == null ? null : l.getLongitude(),
                    l == null ? null : l.getAddress(), l == null ? null : l.getCity(),
                    r.getUrgency() == null ? null : r.getUrgency().name(), r.getCreatedAt(), r.getScheduledAt()));
        }
        return jobs;
    }

    private static boolean isLate(RawJob job, Instant now) {
        Instant limit = now.minus(Duration.ofMinutes(LATE_AFTER_MINUTES));
        if (job.status() == CollectionStatus.PENDING && job.createdAt() != null && job.createdAt().isBefore(limit)) {
            return true;
        }
        return job.status() != CollectionStatus.IN_PROGRESS && job.scheduledAt() != null && job.scheduledAt().isBefore(limit);
    }

    private static String nameOf(Map<String, UserSummary> users, String id) {
        if (id == null) {
            return null;
        }
        UserSummary user = users.get(id);
        return user == null ? null : user.preferredName();
    }

    private static void addIfPresent(Set<String> ids, String id) {
        if (id != null && !id.isBlank()) {
            ids.add(id);
        }
    }

    private record RawJob(String id, boolean sewage, CollectionStatus status, String clientId, String collectorId,
                          Double latitude, Double longitude, String address, String city, String detail,
                          Instant createdAt, Instant scheduledAt) {
    }
}
