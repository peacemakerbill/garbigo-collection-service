package com.garbigo.collection.admin;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Deletes audit entries older than admin.audit.retention-days (0 keeps everything). Runs once a day. */
@Component
@RequiredArgsConstructor
public class AdminAuditPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditPurgeJob.class);

    private final AdminAuditRepository repository;

    @Value("${admin.audit.retention-days:365}")
    private int retentionDays;

    @Scheduled(cron = "0 30 3 * * *")
    public void purge() {
        if (retentionDays <= 0) {
            return;
        }
        long removed = repository.deleteByAtBefore(Instant.now().minus(Duration.ofDays(retentionDays)));
        if (removed > 0) {
            log.info("Removed {} admin audit entries older than {} days", removed, retentionDays);
        }
    }
}
