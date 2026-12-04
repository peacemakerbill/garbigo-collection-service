package com.garbigo.collection.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One change a staff member made through /api/v1/admin. Reads are not recorded. Only the route, the caller and the
 * outcome are kept, never request bodies, so no personal data or secrets end up here.
 */
@Document(collection = "admin_audit")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminAuditEntry {

    @Id
    private String id;

    private String actorId;
    private String actorName;
    private String roles;
    private String method;
    private String path;
    private int status;
    private String ip;

    @Indexed
    private Instant at;
}
