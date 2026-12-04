package com.garbigo.collection.client;

/**
 * One row of auth-service GET /internal/live-locations: where a user last shared their position. ageSeconds is
 * how long ago, worked out from the Redis expiry, because the stored timestamp is not reliable.
 */
public record LiveLocationPoint(String userId, double latitude, double longitude, long ageSeconds) {
}
