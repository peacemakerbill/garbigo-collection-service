package com.garbigo.collection.maps;

import com.garbigo.collection.client.AuthServiceClient;
import com.garbigo.collection.exception.CustomException;
import com.garbigo.collection.exception.NotFoundException;
import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.EtaResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.OptimizedRoute;
import com.garbigo.collection.maps.MapsDtos.Stop;
import com.garbigo.collection.model.CollectionRequest;
import com.garbigo.collection.model.CollectionStatus;
import com.garbigo.collection.model.Location;
import com.garbigo.collection.repository.CollectionRequestRepository;
import com.garbigo.collection.security.CallerRoles;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Joins pickups with the maps service: directions to a pickup, collector ETA and the collector's daily route. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CollectionRouteService {

    private static final Set<String> STAFF = Set.of("ADMIN", "OPERATIONS", "SUPPORT");
    private static final Set<CollectionStatus> OPEN = EnumSet.of(CollectionStatus.ASSIGNED, CollectionStatus.ACCEPTED, CollectionStatus.IN_PROGRESS);

    private final MapsService maps;
    private final CollectionRequestRepository requests;
    private final AuthServiceClient authService;

    private CollectionRequest load(Authentication authentication, String id) {
        CollectionRequest r = requests.findById(id).orElseThrow(() -> new NotFoundException("Request not found: " + id));
        String caller = authentication.getName();
        boolean allowed = caller.equals(r.getClientId()) || caller.equals(r.getCollectorId())
                || CallerRoles.of(authentication).stream().anyMatch(STAFF::contains);
        if (!allowed) {
            throw new AccessDeniedException("You can only see directions for your own requests");
        }
        return r;
    }

    private static LatLng pointOf(CollectionRequest r) {
        Location l = r.getLocation();
        if (l == null || l.getLatitude() == null || l.getLongitude() == null) {
            throw new CustomException("This request has no map location yet");
        }
        return new LatLng(l.getLatitude(), l.getLongitude());
    }

    public DirectionsResult directionsToRequest(Authentication authentication, String id, LatLng from, String mode) {
        CollectionRequest r = load(authentication, id);
        return maps.directions(from, pointOf(r), List.of(), mode, false);
    }

    public EtaResult eta(Authentication authentication, String authorization, String id) {
        CollectionRequest r = load(authentication, id);
        LatLng destination = pointOf(r);
        if (r.getCollectorId() == null) {
            return new EtaResult(id, null, false, null, null, null, null, destination, null);
        }
        JsonNode live;
        try {
            live = authService.getLiveLocation(r.getCollectorId(), authorization);
        } catch (RuntimeException e) {
            log.warn("Could not read the live location of collector {}: {}", r.getCollectorId(), e.getMessage());
            live = null;
        }
        if (live == null || !live.path("active").asBoolean(false) || live.get("latitude") == null || live.get("longitude") == null) {
            return new EtaResult(id, r.getCollectorId(), false, null, null, null, null, destination, null);
        }
        LatLng collector = new LatLng(live.get("latitude").asDouble(), live.get("longitude").asDouble());
        DirectionsResult route = maps.directions(collector, destination, List.of(), "driving", false);
        return new EtaResult(id, r.getCollectorId(), true, route.distanceMeters(), route.durationSeconds(), route.provider(),
                collector, destination, route.polyline());
    }

    public OptimizedRoute collectorRoute(String collectorId, LatLng from, boolean returnToStart, String mode) {
        List<Stop> stops = new ArrayList<>();
        for (CollectionStatus status : OPEN) {
            for (CollectionRequest r : requests.findByCollectorIdAndStatus(collectorId, status)) {
                Location l = r.getLocation();
                if (l == null || l.getLatitude() == null || l.getLongitude() == null) {
                    continue;
                }
                String label = l.getLocationName() != null && !l.getLocationName().isBlank() ? l.getLocationName() : l.getAddress();
                stops.add(new Stop(r.getId(), label, l.getLatitude(), l.getLongitude()));
            }
        }
        if (stops.isEmpty()) {
            throw new NotFoundException("You have no open pickups with a map location");
        }
        return maps.optimize(from, stops, returnToStart, mode);
    }
}
