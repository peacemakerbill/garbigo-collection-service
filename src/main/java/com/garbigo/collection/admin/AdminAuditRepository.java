package com.garbigo.collection.admin;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;

public interface AdminAuditRepository extends MongoRepository<AdminAuditEntry, String> {

    Page<AdminAuditEntry> findAllByOrderByAtDesc(Pageable pageable);

    long deleteByAtBefore(Instant cutoff);
}
