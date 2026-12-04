package com.garbigo.collection.admin;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Everything the admin command centre draws, in one answer. The window is the last {@code days} calendar days in UTC,
 * today included, and every figure also comes for the window just before it so the app can show a change.
 *
 * Counting rules:
 * <ul>
 *   <li>created: requests whose createdAt falls in the window</li>
 *   <li>completed, cancelled, disputed: requests that now have that status and were last updated in the window</li>
 *   <li>rates are shares of finished jobs (completed plus cancelled plus disputed), null when none finished</li>
 *   <li>paid amounts: priced requests created in the window whose payment is PAID, by currency</li>
 * </ul>
 */
public record AnalyticsOverview(
        int days,
        LocalDate from,
        LocalDate to,
        PeriodTotals totals,
        PeriodTotals previous,
        long openNow,
        Map<String, BigDecimal> paidByCurrency,
        Map<String, BigDecimal> previousPaidByCurrency,
        String primaryCurrency,
        List<DayPoint> daily,
        Map<String, Long> byStatus,
        Map<String, Long> byType,
        Map<String, Long> byWasteType,
        List<Long> byHourUtc,
        List<Long> byWeekdayUtc,
        List<AreaCount> topAreas,
        Clients clients,
        Ratings ratings,
        Double averageCompletionHours,
        List<Attention> attention,
        Instant generatedAt) {

    public record PeriodTotals(
            long created,
            long completed,
            long cancelled,
            long disputed,
            Double completionRate,
            Double cancellationRate,
            Double disputeRate) {
    }

    public record DayPoint(LocalDate date, long created, long completed, long cancelled, BigDecimal paid) {
    }

    public record AreaCount(String area, long requests, long completed) {
    }

    public record Clients(long active, long newClients, long returning, long previousActive) {
    }

    public record Ratings(Double average, Double previousAverage, long count, List<Long> distribution) {
    }

    /** One thing that needs a person. severity is info, warning or danger. */
    public record Attention(String key, String label, long count, String severity, String hint) {
    }
}
