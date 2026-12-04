package com.garbigo.collection.admin;

import com.garbigo.collection.exception.CustomException;
import com.garbigo.collection.model.CollectionRequest;
import com.garbigo.collection.model.CollectionStatus;
import com.garbigo.collection.model.Complaint;
import com.garbigo.collection.model.ComplaintStatus;
import com.garbigo.collection.model.PaymentStatus;
import com.garbigo.collection.model.Rating;
import com.garbigo.collection.model.SewageRequest;
import com.garbigo.collection.model.WasteType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The numbers behind the admin command centre. Like AdminStatsService it reads only the fields it needs and groups in
 * Java, which keeps the money figures right (BigDecimal is stored as text, so a database side sum would be zero). It
 * reads every request touched in the last two windows, so for a very large dataset move the heavy parts to
 * aggregations.
 */
@Service
@RequiredArgsConstructor
public class AdminAnalyticsService {

    private static final String UNSPECIFIED = "UNSPECIFIED";
    private static final String UNKNOWN_AREA = "Unknown";
    private static final long LATE_AFTER_MINUTES = 30;
    private static final int STALE_COMPLAINT_DAYS = 7;
    private static final int TOP_AREAS = 8;

    private static final List<CollectionStatus> ACTIVE = List.of(
            CollectionStatus.PENDING, CollectionStatus.ASSIGNED, CollectionStatus.ACCEPTED, CollectionStatus.IN_PROGRESS);

    private final MongoTemplate mongoTemplate;

    public AnalyticsOverview overview(int days) {
        if (days < 1 || days > 365) {
            throw new CustomException("days must be between 1 and 365");
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate from = today.minusDays(days - 1L);
        LocalDate previousFrom = from.minusDays(days);
        Instant start = startOf(from);
        Instant end = startOf(today.plusDays(1));
        Instant previousStart = startOf(previousFrom);

        List<Row> rows = load(previousStart);
        Window now = new Window(start, end);
        Window before = new Window(previousStart, start);

        AnalyticsOverview.PeriodTotals totals = totals(rows, now);
        AnalyticsOverview.PeriodTotals previous = totals(rows, before);

        Map<String, BigDecimal> paid = paidByCurrency(rows, now);
        Map<String, BigDecimal> previousPaid = paidByCurrency(rows, before);
        String primary = paid.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(previousPaid.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null));

        return new AnalyticsOverview(
                days, from, today, totals, previous, openNow(), paid, previousPaid, primary,
                daily(rows, from, today, primary),
                byStatus(rows, now), byType(rows, now), byWasteType(rows, now),
                byHour(rows, now), byWeekday(rows, now),
                topAreas(rows, now),
                clients(rows, now, before, start),
                ratings(now, before),
                averageCompletionHours(rows, now),
                attention(),
                Instant.now());
    }

    // Loading

    private List<Row> load(Instant since) {
        List<Row> rows = new ArrayList<>();
        for (CollectionRequest r : mongoTemplate.find(touchedSince(since), CollectionRequest.class)) {
            rows.add(new Row(false, r.getStatus(), r.getPaymentStatus(), r.getCreatedAt(), r.getUpdatedAt(),
                    r.getQuotedPrice(), r.getCurrency(), cityOf(r.getLocation() == null ? null : r.getLocation().getCity()),
                    r.getClientId(), r.getWasteType()));
        }
        for (SewageRequest r : mongoTemplate.find(touchedSince(since), SewageRequest.class)) {
            rows.add(new Row(true, r.getStatus(), r.getPaymentStatus(), r.getCreatedAt(), r.getUpdatedAt(),
                    r.getQuotedPrice(), r.getCurrency(), cityOf(r.getLocation() == null ? null : r.getLocation().getCity()),
                    r.getClientId(), null));
        }
        return rows;
    }

    private Query touchedSince(Instant since) {
        Query query = new Query(new Criteria().orOperator(
                Criteria.where("createdAt").gte(since),
                Criteria.where("updatedAt").gte(since)));
        query.fields()
                .include("status").include("paymentStatus").include("createdAt").include("updatedAt")
                .include("quotedPrice").include("currency").include("location.city")
                .include("clientId").include("wasteType");
        return query;
    }

    private static String cityOf(String city) {
        return city == null || city.isBlank() ? UNKNOWN_AREA : city.trim();
    }

    // Totals

    private AnalyticsOverview.PeriodTotals totals(List<Row> rows, Window w) {
        long created = 0;
        long completed = 0;
        long cancelled = 0;
        long disputed = 0;
        for (Row r : rows) {
            if (w.has(r.created())) {
                created++;
            }
            if (w.has(r.updated())) {
                if (r.status() == CollectionStatus.COMPLETED) {
                    completed++;
                } else if (r.status() == CollectionStatus.CANCELLED) {
                    cancelled++;
                } else if (r.status() == CollectionStatus.DISPUTED) {
                    disputed++;
                }
            }
        }
        long finished = completed + cancelled + disputed;
        return new AnalyticsOverview.PeriodTotals(created, completed, cancelled, disputed,
                rate(completed, finished), rate(cancelled, finished), rate(disputed, finished));
    }

    private static Double rate(long part, long whole) {
        if (whole <= 0) {
            return null;
        }
        return BigDecimal.valueOf(part).divide(BigDecimal.valueOf(whole), 4, RoundingMode.HALF_UP).doubleValue();
    }

    private Map<String, BigDecimal> paidByCurrency(List<Row> rows, Window w) {
        Map<String, BigDecimal> totals = new TreeMap<>();
        for (Row r : rows) {
            if (r.price() != null && r.payment() == PaymentStatus.PAID && w.has(r.created())) {
                totals.merge(r.currency() == null ? UNSPECIFIED : r.currency(), r.price(), BigDecimal::add);
            }
        }
        return totals;
    }

    private long openNow() {
        Criteria active = Criteria.where("status").in(ACTIVE);
        return mongoTemplate.count(new Query(active), CollectionRequest.class)
                + mongoTemplate.count(new Query(active), SewageRequest.class);
    }

    // Series and breakdowns

    private List<AnalyticsOverview.DayPoint> daily(List<Row> rows, LocalDate from, LocalDate to, String primaryCurrency) {
        Map<LocalDate, long[]> counts = new TreeMap<>();
        Map<LocalDate, BigDecimal> paid = new HashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            counts.put(d, new long[3]);
        }
        for (Row r : rows) {
            long[] created = bucket(counts, r.created());
            if (created != null) {
                created[0]++;
                if (r.price() != null && r.payment() == PaymentStatus.PAID
                        && primaryCurrency != null && primaryCurrency.equals(r.currency() == null ? UNSPECIFIED : r.currency())) {
                    paid.merge(day(r.created()), r.price(), BigDecimal::add);
                }
            }
            long[] updated = bucket(counts, r.updated());
            if (updated != null) {
                if (r.status() == CollectionStatus.COMPLETED) {
                    updated[1]++;
                } else if (r.status() == CollectionStatus.CANCELLED) {
                    updated[2]++;
                }
            }
        }
        List<AnalyticsOverview.DayPoint> points = new ArrayList<>();
        for (Map.Entry<LocalDate, long[]> e : counts.entrySet()) {
            points.add(new AnalyticsOverview.DayPoint(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2],
                    paid.getOrDefault(e.getKey(), BigDecimal.ZERO)));
        }
        return points;
    }

    private static long[] bucket(Map<LocalDate, long[]> counts, Instant at) {
        return at == null ? null : counts.get(day(at));
    }

    private static LocalDate day(Instant at) {
        return at.atZone(ZoneOffset.UTC).toLocalDate();
    }

    private Map<String, Long> byStatus(List<Row> rows, Window w) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (CollectionStatus s : CollectionStatus.values()) {
            out.put(s.name(), 0L);
        }
        for (Row r : rows) {
            if (w.has(r.created()) && r.status() != null) {
                out.merge(r.status().name(), 1L, Long::sum);
            }
        }
        return out;
    }

    private Map<String, Long> byType(List<Row> rows, Window w) {
        long pickups = 0;
        long septic = 0;
        for (Row r : rows) {
            if (w.has(r.created())) {
                if (r.sewage()) {
                    septic++;
                } else {
                    pickups++;
                }
            }
        }
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("PICKUP", pickups);
        out.put("SEPTIC", septic);
        return out;
    }

    private Map<String, Long> byWasteType(List<Row> rows, Window w) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (WasteType t : WasteType.values()) {
            out.put(t.name(), 0L);
        }
        for (Row r : rows) {
            if (!r.sewage() && r.waste() != null && w.has(r.created())) {
                out.merge(r.waste().name(), 1L, Long::sum);
            }
        }
        return out;
    }

    private List<Long> byHour(List<Row> rows, Window w) {
        long[] hours = new long[24];
        for (Row r : rows) {
            if (w.has(r.created())) {
                hours[r.created().atZone(ZoneOffset.UTC).getHour()]++;
            }
        }
        return toList(hours);
    }

    private List<Long> byWeekday(List<Row> rows, Window w) {
        long[] weekdays = new long[7];
        for (Row r : rows) {
            if (w.has(r.created())) {
                weekdays[r.created().atZone(ZoneOffset.UTC).getDayOfWeek().getValue() - 1]++;
            }
        }
        return toList(weekdays);
    }

    private static List<Long> toList(long[] values) {
        List<Long> list = new ArrayList<>(values.length);
        for (long v : values) {
            list.add(v);
        }
        return list;
    }

    private List<AnalyticsOverview.AreaCount> topAreas(List<Row> rows, Window w) {
        Map<String, long[]> byArea = new HashMap<>();
        for (Row r : rows) {
            if (w.has(r.created())) {
                long[] counts = byArea.computeIfAbsent(r.city(), k -> new long[2]);
                counts[0]++;
                if (r.status() == CollectionStatus.COMPLETED) {
                    counts[1]++;
                }
            }
        }
        return byArea.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, long[]>>comparingLong(e -> e.getValue()[0]).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(TOP_AREAS)
                .map(e -> new AnalyticsOverview.AreaCount(e.getKey(), e.getValue()[0], e.getValue()[1]))
                .toList();
    }

    // Clients, ratings, timing

    private AnalyticsOverview.Clients clients(List<Row> rows, Window now, Window before, Instant start) {
        Set<String> active = new HashSet<>();
        Set<String> previousActive = new HashSet<>();
        for (Row r : rows) {
            if (r.clientId() == null) {
                continue;
            }
            if (now.has(r.created())) {
                active.add(r.clientId());
            } else if (before.has(r.created())) {
                previousActive.add(r.clientId());
            }
        }
        Set<String> seenBefore = new HashSet<>();
        Query older = new Query(Criteria.where("createdAt").lt(start));
        seenBefore.addAll(mongoTemplate.findDistinct(older, "clientId", CollectionRequest.class, String.class));
        seenBefore.addAll(mongoTemplate.findDistinct(older, "clientId", SewageRequest.class, String.class));

        long fresh = active.stream().filter(id -> !seenBefore.contains(id)).count();
        return new AnalyticsOverview.Clients(active.size(), fresh, active.size() - fresh, previousActive.size());
    }

    private AnalyticsOverview.Ratings ratings(Window now, Window before) {
        Query query = new Query(Criteria.where("createdAt").gte(before.from()).lt(now.to()));
        query.fields().include("score").include("createdAt");
        long[] distribution = new long[5];
        long count = 0;
        long sum = 0;
        long previousCount = 0;
        long previousSum = 0;
        for (Rating rating : mongoTemplate.find(query, Rating.class)) {
            int score = Math.max(1, Math.min(5, rating.getScore()));
            if (now.has(rating.getCreatedAt())) {
                distribution[score - 1]++;
                count++;
                sum += score;
            } else if (before.has(rating.getCreatedAt())) {
                previousCount++;
                previousSum += score;
            }
        }
        return new AnalyticsOverview.Ratings(
                count == 0 ? null : round2((double) sum / count),
                previousCount == 0 ? null : round2((double) previousSum / previousCount),
                count, toList(distribution));
    }

    private Double averageCompletionHours(List<Row> rows, Window w) {
        double totalHours = 0;
        long counted = 0;
        for (Row r : rows) {
            if (r.status() == CollectionStatus.COMPLETED && w.has(r.updated()) && r.created() != null) {
                totalHours += Duration.between(r.created(), r.updated()).toMinutes() / 60.0;
                counted++;
            }
        }
        return counted == 0 ? null : round2(totalHours / counted);
    }

    private static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    // Needs attention

    private List<AnalyticsOverview.Attention> attention() {
        Instant late = Instant.now().minus(Duration.ofMinutes(LATE_AFTER_MINUTES));
        Instant stale = Instant.now().minus(Duration.ofDays(STALE_COMPLAINT_DAYS));

        long waiting = countBoth(Criteria.where("status").is(CollectionStatus.PENDING).and("createdAt").lt(late));
        long overdue = countBoth(Criteria.where("status")
                .in(CollectionStatus.PENDING, CollectionStatus.ASSIGNED, CollectionStatus.ACCEPTED)
                .and("scheduledAt").lt(late));
        long disputed = countBoth(Criteria.where("status").is(CollectionStatus.DISPUTED));
        long failedPayments = countBoth(Criteria.where("paymentStatus").is(PaymentStatus.FAILED));
        long openComplaints = mongoTemplate.count(
                new Query(Criteria.where("status").is(ComplaintStatus.OPEN)), Complaint.class);
        long staleComplaints = mongoTemplate.count(new Query(Criteria.where("status").ne(ComplaintStatus.RESOLVED)
                .and("createdAt").lt(stale)), Complaint.class);

        List<AnalyticsOverview.Attention> list = new ArrayList<>();
        list.add(new AnalyticsOverview.Attention("waiting", "Requests waiting for a collector", waiting,
                waiting > 0 ? "warning" : "info", "No collector has taken them after " + LATE_AFTER_MINUTES + " minutes"));
        list.add(new AnalyticsOverview.Attention("overdue", "Jobs past their time", overdue,
                overdue > 0 ? "danger" : "info", "Booked time passed more than " + LATE_AFTER_MINUTES + " minutes ago"));
        list.add(new AnalyticsOverview.Attention("disputes", "Disputed jobs", disputed,
                disputed > 0 ? "danger" : "info", "A client says the job was not done"));
        list.add(new AnalyticsOverview.Attention("complaints", "Open complaints", openComplaints,
                openComplaints > 0 ? "warning" : "info", "Waiting for staff to pick them up"));
        list.add(new AnalyticsOverview.Attention("staleComplaints", "Complaints older than " + STALE_COMPLAINT_DAYS + " days",
                staleComplaints, staleComplaints > 0 ? "danger" : "info", "Still not resolved"));
        list.add(new AnalyticsOverview.Attention("payments", "Failed payments", failedPayments,
                failedPayments > 0 ? "warning" : "info", "The wallet could not take the money"));
        return list;
    }

    private long countBoth(Criteria criteria) {
        return mongoTemplate.count(new Query(criteria), CollectionRequest.class)
                + mongoTemplate.count(new Query(criteria), SewageRequest.class);
    }

    private static Instant startOf(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    // Small types

    private record Row(boolean sewage, CollectionStatus status, PaymentStatus payment, Instant created, Instant updated,
                       BigDecimal price, String currency, String city, String clientId, WasteType waste) {
    }

    /** A half open time range, from inclusive and to exclusive. */
    private record Window(Instant from, Instant to) {
        boolean has(Instant at) {
            return at != null && !at.isBefore(from) && at.isBefore(to);
        }
    }
}
