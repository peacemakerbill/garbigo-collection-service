package com.garbigo.collection.admin;

import com.garbigo.collection.model.UserSummary;
import com.garbigo.collection.security.CallerRoles;
import com.garbigo.collection.service.UserSummaryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;

/**
 * Records every change (POST, PUT, PATCH, DELETE) made under /api/v1/admin. It runs after the security filters, so
 * the caller is known, and it never fails a request: if the entry cannot be saved it logs and moves on.
 */
@Component
@RequiredArgsConstructor
public class AdminAuditInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditInterceptor.class);
    private static final Set<String> CHANGES = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final AdminAuditRepository repository;
    private final UserSummaryService userSummaryService;

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (!CHANGES.contains(request.getMethod())) {
            return;
        }
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth == null || !auth.isAuthenticated()) {
                return;
            }
            String actorId = String.valueOf(auth.getPrincipal());
            String name = userSummaryService.findById(actorId).map(UserSummary::preferredName).orElse(null);
            repository.save(AdminAuditEntry.builder()
                    .actorId(actorId)
                    .actorName(name)
                    .roles(String.join(",", new TreeSet<>(CallerRoles.of(auth))))
                    .method(request.getMethod())
                    .path(request.getRequestURI())
                    .status(response.getStatus())
                    .ip(request.getRemoteAddr())
                    .at(Instant.now())
                    .build());
        } catch (RuntimeException e) {
            log.warn("Could not record admin audit entry: {}", e.getMessage());
        }
    }
}
