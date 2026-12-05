package com.garbigo.collection.admin;

import com.garbigo.collection.model.CollectionRequest;
import com.garbigo.collection.model.Complaint;
import com.garbigo.collection.model.Rating;
import com.garbigo.collection.model.SewageRequest;
import com.garbigo.collection.model.UserSummary;
import org.bson.Document;
import org.springframework.amqp.rabbit.connection.Connection;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

/** Checks the stores this service depends on and whether the other Garbigo services answer. Nothing here changes data. */
@Service
public class SystemHealthService {

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(2);

    private final MongoTemplate mongoTemplate;
    private final StringRedisTemplate redisTemplate;
    private final ObjectProvider<ConnectionFactory> rabbit;
    private final AdminAuditRepository auditRepository;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(PROBE_TIMEOUT).build();

    private final String authUrl;
    private final String walletUrl;
    private final String messengerUrl;
    private final String c2bUrl;

    public SystemHealthService(MongoTemplate mongoTemplate,
                               StringRedisTemplate redisTemplate,
                               ObjectProvider<ConnectionFactory> rabbit,
                               AdminAuditRepository auditRepository,
                               @Value("${services.auth.base-url}") String authUrl,
                               @Value("${services.wallet.base-url}") String walletUrl,
                               @Value("${services.messenger.base-url}") String messengerUrl,
                               @Value("${services.c2b.base-url:http://localhost:8090}") String c2bUrl) {
        this.mongoTemplate = mongoTemplate;
        this.redisTemplate = redisTemplate;
        this.rabbit = rabbit;
        this.auditRepository = auditRepository;
        this.authUrl = authUrl;
        this.walletUrl = walletUrl;
        this.messengerUrl = messengerUrl;
        this.c2bUrl = c2bUrl;
    }

    public SystemHealth check() {
        List<SystemHealth.Check> checks = new ArrayList<>();
        checks.add(timed("mongo", "MongoDB", "store", "Collection database", this::pingMongo));
        checks.add(timed("redis", "Redis", "store", "Rate limits and sign out list", this::pingRedis));
        checks.add(timed("rabbit", "RabbitMQ", "store", "Events between services", this::pingRabbit));
        // Each service has its own public health address. Only the messenger runs the Spring actuator.
        checks.add(probe("auth", "Auth service", authUrl, "/health"));
        checks.add(probe("wallet", "Wallet service", walletUrl, "/system/health"));
        checks.add(probe("messenger", "Messenger service", messengerUrl, "/actuator/health"));
        checks.add(probe("c2b", "M-Pesa service", c2bUrl, "/health"));

        boolean anyDown = checks.stream().anyMatch(c -> "DOWN".equals(c.status()));
        boolean anyWeak = checks.stream().anyMatch(c -> !"UP".equals(c.status()) && !"DOWN".equals(c.status()));
        String overall = anyDown ? "DEGRADED" : anyWeak ? "OK_WITH_NOTES" : "OK";

        SystemHealth.Data data = new SystemHealth.Data(
                mongoTemplate.estimatedCount(CollectionRequest.class),
                mongoTemplate.estimatedCount(SewageRequest.class),
                mongoTemplate.estimatedCount(Complaint.class),
                mongoTemplate.estimatedCount(Rating.class),
                mongoTemplate.estimatedCount(UserSummary.class),
                auditRepository.count());
        return new SystemHealth(overall, checks, data, Instant.now());
    }

    private String pingMongo() {
        mongoTemplate.executeCommand(new Document("ping", 1));
        return "Answered a ping";
    }

    private String pingRedis() {
        redisTemplate.hasKey("garbigo:health:probe");
        return "Answered a read";
    }

    private String pingRabbit() throws Exception {
        ConnectionFactory factory = rabbit.getIfAvailable();
        if (factory == null) {
            return null;
        }
        Connection connection = factory.createConnection();
        try {
            return connection.isOpen() ? "Connection open" : "Connection closed";
        } finally {
            connection.close();
        }
    }

    /** Runs one check and times it. A null detail means the part is not set up here and reports UNKNOWN. */
    private SystemHealth.Check timed(String key, String label, String kind, String what, Callable<String> action) {
        long started = System.nanoTime();
        try {
            String detail = action.call();
            long ms = (System.nanoTime() - started) / 1_000_000;
            if (detail == null) {
                return new SystemHealth.Check(key, label, kind, "UNKNOWN", ms, "Not set up in this service");
            }
            return new SystemHealth.Check(key, label, kind, "UP", ms, what + ". " + detail);
        } catch (Exception e) {
            long ms = (System.nanoTime() - started) / 1_000_000;
            return new SystemHealth.Check(key, label, kind, "DOWN", ms, what + ". " + shorten(e));
        }
    }

    /**
     * Asks a service for its health page. A 2xx answer is UP, any other HTTP answer proves it is running (REACHABLE), and a
     * refused connection proves it is not (DOWN). [path] is the public health address of that service.
     */
    private SystemHealth.Check probe(String key, String label, String baseUrl, String path) {
        long started = System.nanoTime();
        String root = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(root + path))
                    .timeout(PROBE_TIMEOUT).GET().build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            long ms = (System.nanoTime() - started) / 1_000_000;
            int code = response.statusCode();
            if (code >= 200 && code < 300) {
                return new SystemHealth.Check(key, label, "service", "UP", ms, "Health page answered " + code);
            }
            return new SystemHealth.Check(key, label, "service", "REACHABLE", ms,
                    "Running, health page answered " + code);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new SystemHealth.Check(key, label, "service", "UNKNOWN", 0, "Check was interrupted");
        } catch (Exception e) {
            long ms = (System.nanoTime() - started) / 1_000_000;
            return new SystemHealth.Check(key, label, "service", "DOWN", ms,
                    "Could not connect to " + root + " (" + shorten(e) + ")");
        }
    }

    private static String shorten(Exception e) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return message.length() > 140 ? message.substring(0, 140) : message;
    }
}
