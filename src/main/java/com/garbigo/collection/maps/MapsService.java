package com.garbigo.collection.maps;

import com.garbigo.collection.exception.CustomException;
import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.MapsStatus;
import com.garbigo.collection.maps.MapsDtos.OptimizedRoute;
import com.garbigo.collection.maps.MapsDtos.OrderedStop;
import com.garbigo.collection.maps.MapsDtos.PlaceDetails;
import com.garbigo.collection.maps.MapsDtos.PlaceSearchResponse;
import com.garbigo.collection.maps.MapsDtos.PlaceSuggestion;
import com.garbigo.collection.maps.MapsDtos.RouteLeg;
import com.garbigo.collection.maps.MapsDtos.Stop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Places, addresses, directions and route optimisation for the apps. Google is tried first when a key is set. When
 * Google is not configured, or fails and MAPS_FALLBACK_TO_OSM is true, OpenStreetMap answers instead, and every answer
 * says which provider produced it. Results are cached for a few minutes so a client that retypes the same search or
 * reopens the same route does not cost a paid request.
 */
@Slf4j
@Service
public class MapsService {

    static final int MAX_STOPS = 25;

    private final GoogleMapsClient google;
    private final OpenStreetMapClient osm;
    private final boolean fallbackToOsm;
    private final long cacheTtlMillis;
    private final String country;
    private final String language;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private record CacheEntry(Object value, long expiresAt) {
    }

    public MapsService(GoogleMapsClient google, OpenStreetMapClient osm,
                       @Value("${maps.fallback-to-osm:true}") boolean fallbackToOsm,
                       @Value("${maps.cache-ttl-seconds:300}") long cacheTtlSeconds,
                       @Value("${maps.country:ke}") String country,
                       @Value("${maps.language:en}") String language) {
        this.google = google;
        this.osm = osm;
        this.fallbackToOsm = fallbackToOsm;
        this.cacheTtlMillis = cacheTtlSeconds * 1000L;
        this.country = country;
        this.language = language;
    }

    public MapsStatus status() {
        return new MapsStatus(google.available(), providers().isEmpty() ? "none" : providers().get(0).name(), fallbackToOsm, country, language);
    }

    private List<MapsProvider> providers() {
        List<MapsProvider> list = new ArrayList<>();
        if (google.available()) {
            list.add(google);
        }
        if (osm.available() && (fallbackToOsm || !google.available())) {
            list.add(osm);
        }
        return list;
    }

    /** Tries each provider in order and returns the first answer that is not empty. */
    private <T> Optional<T> firstAnswer(String what, Function<MapsProvider, Optional<T>> call) {
        List<MapsProvider> list = providers();
        if (list.isEmpty()) {
            throw new CustomException("No maps provider is available. Set GOOGLE_MAPS_API_KEY, or turn MAPS_OSM_ENABLED back on.");
        }
        RuntimeException last = null;
        for (MapsProvider p : list) {
            try {
                Optional<T> answer = call.apply(p);
                if (answer.isPresent()) {
                    return answer;
                }
            } catch (RuntimeException e) {
                last = e;
                log.warn("Maps provider {} failed for {}: {}", p.name(), what, e.getMessage());
            }
        }
        if (last != null && list.size() == 1) {
            throw new CustomException("The maps provider is unavailable right now. Try again in a moment.");
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, java.util.function.Supplier<T> loader) {
        long now = System.currentTimeMillis();
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAt() > now) {
            return (T) hit.value();
        }
        T value = loader.get();
        if (cache.size() > 2000) {
            cache.entrySet().removeIf(e -> e.getValue().expiresAt() <= now);
            if (cache.size() > 2000) {
                cache.clear();
            }
        }
        cache.put(key, new CacheEntry(value, now + cacheTtlMillis));
        return value;
    }

    public PlaceSearchResponse suggest(String query, LatLng bias, String sessionToken, int limit) {
        String q = query == null ? "" : query.trim();
        if (q.length() < 2) {
            return new PlaceSearchResponse(status().provider(), List.of());
        }
        int n = Math.max(1, Math.min(limit, 10));
        String key = "s|" + q.toLowerCase() + "|" + (bias == null ? "" : String.format("%.2f,%.2f", bias.lat(), bias.lng())) + "|" + n;
        return cached(key, () -> {
            String[] used = {status().provider()};
            List<PlaceSuggestion> found = firstAnswer("place search", p -> {
                List<PlaceSuggestion> r = p.suggest(q, bias, sessionToken, n);
                used[0] = p.name();
                return r.isEmpty() ? Optional.<List<PlaceSuggestion>>empty() : Optional.of(r);
            }).orElse(List.of());
            return new PlaceSearchResponse(used[0], found);
        });
    }

    public PlaceDetails details(String placeId, String sessionToken) {
        if (placeId == null || placeId.isBlank()) {
            throw new CustomException("placeId is required");
        }
        return cached("d|" + placeId, () -> firstAnswer("place details", p -> p.details(placeId, sessionToken))
                .orElseThrow(() -> new CustomException("No place found for that id")));
    }

    public Optional<PlaceDetails> reverse(LatLng point) {
        validate(point, "coordinates");
        return cached(String.format("r|%.5f,%.5f", point.lat(), point.lng()), () -> firstAnswer("reverse geocoding", p -> p.reverse(point)));
    }

    public Optional<PlaceDetails> forward(String address) {
        if (address == null || address.isBlank()) {
            throw new CustomException("address is required");
        }
        return cached("f|" + address.trim().toLowerCase(), () -> firstAnswer("geocoding", p -> p.forward(address.trim())));
    }

    public DirectionsResult directions(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode, boolean optimize) {
        validate(origin, "origin");
        validate(destination, "destination");
        List<LatLng> via = waypoints == null ? List.of() : waypoints;
        if (via.size() > MAX_STOPS) {
            throw new CustomException("At most " + MAX_STOPS + " waypoints are allowed");
        }
        via.forEach(w -> validate(w, "waypoint"));
        StringBuilder key = new StringBuilder(String.format("rt|%.5f,%.5f|%.5f,%.5f|%s|%s", origin.lat(), origin.lng(), destination.lat(), destination.lng(), mode, optimize));
        via.forEach(w -> key.append(String.format("|%.5f,%.5f", w.lat(), w.lng())));
        DirectionsResult result = cached(key.toString(), () -> firstAnswer("directions", p -> p.directions(origin, destination, via, mode, optimize))
                .orElseGet(() -> straightLine(origin, destination, via)));
        return result.withLinks(NavigationLinksBuilder.build(origin, destination, via, mode));
    }

    /** Last resort when no provider can route: a straight line with a rough time at 30 km/h, marked as estimated. */
    private DirectionsResult straightLine(LatLng origin, LatLng destination, List<LatLng> via) {
        List<LatLng> pts = new ArrayList<>();
        pts.add(origin);
        pts.addAll(via);
        pts.add(destination);
        List<RouteLeg> legs = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < pts.size() - 1; i++) {
            int d = (int) Math.round(RouteOptimizer.distance(pts.get(i), pts.get(i + 1)) * 1.3);
            legs.add(new RouteLeg(d, (int) Math.round(d / (30_000.0 / 3600.0))));
            total += d;
        }
        int seconds = (int) Math.round(total / (30_000.0 / 3600.0));
        return new DirectionsResult("estimate", total, seconds, Polylines.encode(pts), legs, List.of(), List.of(), null, true);
    }

    public OptimizedRoute optimize(LatLng origin, List<Stop> stops, boolean returnToOrigin, String mode) {
        validate(origin, "origin");
        if (stops == null || stops.isEmpty()) {
            throw new CustomException("At least one stop is required");
        }
        if (stops.size() > MAX_STOPS) {
            throw new CustomException("At most " + MAX_STOPS + " stops are allowed");
        }
        stops.forEach(s -> validate(new LatLng(s.lat(), s.lng()), "stop " + s.id()));
        if (stops.size() == 1) {
            Stop only = stops.get(0);
            DirectionsResult r = directions(origin, new LatLng(only.lat(), only.lng()), List.of(), mode, false);
            return new OptimizedRoute(r.provider(), List.of(ordered(0, only, r.legs().isEmpty() ? null : r.legs().get(0))), r);
        }
        List<Integer> order = null;
        DirectionsResult route = null;
        if (google.available()) {
            // Google picks the order itself: the farthest stop is the destination, or the origin when the trip returns.
            try {
                int last = returnToOrigin ? -1 : farthest(origin, stops);
                List<Integer> idx = new ArrayList<>();
                for (int i = 0; i < stops.size(); i++) {
                    if (i != last) {
                        idx.add(i);
                    }
                }
                List<LatLng> via = new ArrayList<>();
                idx.forEach(i -> via.add(new LatLng(stops.get(i).lat(), stops.get(i).lng())));
                LatLng dest = returnToOrigin ? origin : new LatLng(stops.get(last).lat(), stops.get(last).lng());
                Optional<DirectionsResult> r = google.directions(origin, dest, via, mode, true);
                if (r.isPresent()) {
                    List<Integer> chosen = new ArrayList<>();
                    List<Integer> g = r.get().waypointOrder();
                    for (int k = 0; k < idx.size(); k++) {
                        chosen.add(idx.get(g.isEmpty() ? k : g.get(k)));
                    }
                    if (!returnToOrigin) {
                        chosen.add(last);
                    }
                    order = chosen;
                    route = r.get().withLinks(NavigationLinksBuilder.build(origin, dest, via, mode));
                }
            } catch (RuntimeException e) {
                log.warn("Google route optimisation failed, ordering locally: {}", e.getMessage());
            }
        }
        if (order == null) {
            order = RouteOptimizer.order(origin, stops, returnToOrigin);
            List<LatLng> pts = new ArrayList<>();
            order.forEach(i -> pts.add(new LatLng(stops.get(i).lat(), stops.get(i).lng())));
            LatLng dest = returnToOrigin ? origin : pts.get(pts.size() - 1);
            List<LatLng> via = returnToOrigin ? pts : pts.subList(0, pts.size() - 1);
            route = directions(origin, dest, new ArrayList<>(via), mode, false);
        }
        List<OrderedStop> out = new ArrayList<>();
        List<RouteLeg> legs = route.legs();
        for (int k = 0; k < order.size(); k++) {
            out.add(ordered(k, stops.get(order.get(k)), k < legs.size() ? legs.get(k) : null));
        }
        return new OptimizedRoute(route.provider(), out, route);
    }

    private static int farthest(LatLng origin, List<Stop> stops) {
        int best = 0;
        double bestD = -1;
        for (int i = 0; i < stops.size(); i++) {
            double d = RouteOptimizer.haversine(origin.lat(), origin.lng(), stops.get(i).lat(), stops.get(i).lng());
            if (d > bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static OrderedStop ordered(int order, Stop s, RouteLeg leg) {
        return new OrderedStop(order + 1, s.id(), s.label(), s.lat(), s.lng(),
                leg == null ? 0 : leg.distanceMeters(), leg == null ? 0 : leg.durationSeconds());
    }

    private static void validate(LatLng p, String what) {
        if (p == null || Double.isNaN(p.lat()) || Double.isNaN(p.lng()) || Math.abs(p.lat()) > 90 || Math.abs(p.lng()) > 180) {
            throw new CustomException("A valid " + what + " (lat between -90 and 90, lng between -180 and 180) is required");
        }
    }
}
