package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.DirectionsRequest;
import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.EtaResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.MapsStatus;
import com.garbigo.collection.maps.MapsDtos.OptimizeRequest;
import com.garbigo.collection.maps.MapsDtos.OptimizedRoute;
import com.garbigo.collection.maps.MapsDtos.PlaceDetails;
import com.garbigo.collection.maps.MapsDtos.PlaceSearchResponse;
import com.garbigo.collection.dto.MessageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Google Maps backed places, addresses, directions, collector ETA and route optimisation. Everything here needs a
 * signed in user. The Google key stays on the server. See maps.* in application.yml.
 */
@RestController
@RequestMapping("/api/v1/maps")
@RequiredArgsConstructor
public class MapsController {

    private final MapsService maps;
    private final CollectionRouteService routes;

    @GetMapping("/status")
    public ResponseEntity<MapsStatus> status() {
        return ResponseEntity.ok(maps.status());
    }

    @GetMapping("/places/suggest")
    public ResponseEntity<PlaceSearchResponse> suggest(
            @RequestParam("q") String query,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng,
            @RequestParam(required = false) String session,
            @RequestParam(defaultValue = "6") int limit) {
        LatLng bias = lat != null && lng != null ? new LatLng(lat, lng) : null;
        return ResponseEntity.ok(maps.suggest(query, bias, session, limit));
    }

    @GetMapping("/places/details")
    public ResponseEntity<PlaceDetails> details(@RequestParam String placeId, @RequestParam(required = false) String session) {
        return ResponseEntity.ok(maps.details(placeId, session));
    }

    @GetMapping("/geocode/reverse")
    public ResponseEntity<?> reverse(@RequestParam double lat, @RequestParam double lng) {
        return maps.reverse(new LatLng(lat, lng))
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(new MessageResponse("No address found at that point")));
    }

    @GetMapping("/geocode")
    public ResponseEntity<?> geocode(@RequestParam String address) {
        return maps.forward(address)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(404).body(new MessageResponse("No place found for that address")));
    }

    @PostMapping("/directions")
    public ResponseEntity<DirectionsResult> directions(@RequestBody DirectionsRequest request) {
        List<LatLng> via = request.waypoints() == null ? List.of() : request.waypoints();
        return ResponseEntity.ok(maps.directions(request.origin(), request.destination(), via, request.mode(),
                Boolean.TRUE.equals(request.optimize())));
    }

    @PostMapping("/route/optimize")
    public ResponseEntity<OptimizedRoute> optimize(@RequestBody OptimizeRequest request) {
        return ResponseEntity.ok(maps.optimize(request.origin(), request.stops(), Boolean.TRUE.equals(request.returnToOrigin()), request.mode()));
    }

    /** Directions from where the caller is to a request's location. The client, the collector and staff may ask. */
    @GetMapping("/collections/{id}/directions")
    public ResponseEntity<DirectionsResult> toRequest(
            Authentication authentication,
            @PathVariable String id,
            @RequestParam double fromLat,
            @RequestParam double fromLng,
            @RequestParam(defaultValue = "driving") String mode) {
        return ResponseEntity.ok(routes.directionsToRequest(authentication, id, new LatLng(fromLat, fromLng), mode));
    }

    /** How far away the assigned collector is, from their live location, and how long until they arrive. */
    @GetMapping("/collections/{id}/eta")
    public ResponseEntity<EtaResult> eta(
            Authentication authentication,
            @RequestHeader("Authorization") String authorization,
            @PathVariable String id) {
        return ResponseEntity.ok(routes.eta(authentication, authorization, id));
    }

    /** The collector's open jobs in the best order to visit them, with turn by turn directions for the whole trip. */
    @GetMapping("/collector/route")
    @PreAuthorize("hasRole('COLLECTOR')")
    public ResponseEntity<OptimizedRoute> collectorRoute(
            Authentication authentication,
            @RequestParam double fromLat,
            @RequestParam double fromLng,
            @RequestParam(defaultValue = "false") boolean returnToStart,
            @RequestParam(defaultValue = "driving") String mode) {
        return ResponseEntity.ok(routes.collectorRoute(authentication.getName(), new LatLng(fromLat, fromLng), returnToStart, mode));
    }
}
