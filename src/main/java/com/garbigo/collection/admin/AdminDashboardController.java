package com.garbigo.collection.admin;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read only endpoints behind the admin command centre in the app. Each one is limited to the staff roles that need it.
 * Changes made anywhere under /api/v1/admin are recorded by AdminAuditInterceptor and listed by /audit.
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminDashboardController {

    private static final int MAX_AUDIT_PAGE = 100;

    private final AdminAnalyticsService analyticsService;
    private final LiveOpsService liveOpsService;
    private final SystemHealthService systemHealthService;
    private final AdminAuditRepository auditRepository;

    /** Trends, breakdowns and the needs attention list for the last days days (1 to 365, default 30). */
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATIONS', 'FINANCE')")
    @GetMapping("/analytics/overview")
    public ResponseEntity<AnalyticsOverview> overview(@RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(analyticsService.overview(days));
    }

    /** Collectors on the map and every open job, for the live operations view. */
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATIONS', 'SUPPORT')")
    @GetMapping("/ops/live")
    public ResponseEntity<LiveOps> live() {
        return ResponseEntity.ok(liveOpsService.snapshot());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/system/health")
    public ResponseEntity<SystemHealth> health() {
        return ResponseEntity.ok(systemHealthService.check());
    }

    /** The newest changes first. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/audit")
    public ResponseEntity<Page<AdminAuditEntry>> audit(@RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "30") int size) {
        int safeSize = Math.max(1, Math.min(size, MAX_AUDIT_PAGE));
        return ResponseEntity.ok(auditRepository.findAllByOrderByAtDesc(PageRequest.of(Math.max(0, page), safeSize)));
    }
}
