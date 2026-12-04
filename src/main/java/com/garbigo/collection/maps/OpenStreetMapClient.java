package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.PlaceDetails;
import com.garbigo.collection.maps.MapsDtos.PlaceSuggestion;
import com.garbigo.collection.maps.MapsDtos.RouteLeg;
import com.garbigo.collection.maps.MapsDtos.RouteStep;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.garbigo.collection.maps.MapsJson.list;
import static com.garbigo.collection.maps.MapsJson.map;
import static com.garbigo.collection.maps.MapsJson.meters;
import static com.garbigo.collection.maps.MapsJson.number;
import static com.garbigo.collection.maps.MapsJson.seconds;
import static com.garbigo.collection.maps.MapsJson.text;

/**
 * The free fallback: Nominatim for search and addresses, OSRM for routes. Both are public servers with fair use
 * limits, so point NOMINATIM_URL and OSRM_URL at your own instances before real traffic. It is used when no Google key
 * is set, or when Google fails and MAPS_FALLBACK_TO_OSM is true.
 */
@Component
public class OpenStreetMapClient implements MapsProvider {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<List<Map<String, Object>>> JSON_LIST = new ParameterizedTypeReference<>() {
    };

    private final String nominatim;
    private final String osrm;
    private final String language;
    private final String country;
    private final boolean enabled;
    private final RestClient http;

    public OpenStreetMapClient(@Value("${maps.osm.nominatim-url:https://nominatim.openstreetmap.org}") String nominatim,
                               @Value("${maps.osm.osrm-url:https://router.project-osrm.org}") String osrm,
                               @Value("${maps.osm.enabled:true}") boolean enabled,
                               @Value("${maps.language:en}") String language,
                               @Value("${maps.country:ke}") String country,
                               @Value("${maps.timeout-seconds:8}") int timeoutSeconds,
                               @Value("${app.support-email:support@garbigo.com}") String supportEmail) {
        this.nominatim = nominatim.replaceAll("/+$", "");
        this.osrm = osrm.replaceAll("/+$", "");
        this.enabled = enabled;
        this.language = language;
        this.country = country == null ? "" : country.trim().toLowerCase(Locale.ROOT);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        // Nominatim refuses requests that do not say who is asking.
        this.http = RestClient.builder().requestFactory(factory)
                .defaultHeader("User-Agent", "GarbigoCollectionService/1.0 (" + supportEmail + ")").build();
    }

    @Override
    public String name() {
        return "osm";
    }

    @Override
    public boolean available() {
        return enabled;
    }

    @Override
    public List<PlaceSuggestion> suggest(String query, LatLng bias, String sessionToken, int limit) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(nominatim + "/search")
                .queryParam("q", query).queryParam("format", "jsonv2").queryParam("limit", limit)
                .queryParam("addressdetails", 1).queryParam("accept-language", language);
        if (!country.isEmpty()) {
            uri.queryParam("countrycodes", country);
        }
        if (bias != null) {
            double d = 0.5;
            uri.queryParam("viewbox", (bias.lng() - d) + "," + (bias.lat() + d) + "," + (bias.lng() + d) + "," + (bias.lat() - d));
        }
        List<Map<String, Object>> rows = http.get().uri(uri.build().encode().toUri()).retrieve().body(JSON_LIST);
        List<PlaceSuggestion> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> row : rows) {
            Double lat = number(row.get("lat"));
            Double lng = number(row.get("lon"));
            if (lat == null || lng == null) {
                continue;
            }
            String display = text(row.get("display_name"));
            String title = text(row.get("name"));
            if (title.isEmpty()) {
                title = display.split(",")[0];
            }
            String subtitle = display.startsWith(title) ? display.substring(title.length()).replaceFirst("^,\\s*", "") : display;
            out.add(new PlaceSuggestion(pointId(lat, lng), title, subtitle, display, lat, lng, name()));
        }
        return out;
    }

    @Override
    public Optional<PlaceDetails> details(String placeId, String sessionToken) {
        if (placeId == null || !placeId.startsWith("osm:")) {
            return Optional.empty();
        }
        String[] parts = placeId.substring(4).split(",");
        if (parts.length != 2) {
            return Optional.empty();
        }
        Double lat = number(parts[0]);
        Double lng = number(parts[1]);
        return lat == null || lng == null ? Optional.empty() : reverse(new LatLng(lat, lng));
    }

    @Override
    public Optional<PlaceDetails> reverse(LatLng point) {
        URIHolder uri = new URIHolder(UriComponentsBuilder.fromUriString(nominatim + "/reverse")
                .queryParam("lat", point.lat()).queryParam("lon", point.lng()).queryParam("format", "jsonv2")
                .queryParam("addressdetails", 1).queryParam("accept-language", language));
        Map<String, Object> row = http.get().uri(uri.value()).retrieve().body(JSON);
        return fromRow(row, point.lat(), point.lng());
    }

    @Override
    public Optional<PlaceDetails> forward(String address) {
        List<PlaceSuggestion> found = suggest(address, null, null, 1);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        PlaceSuggestion s = found.get(0);
        return Optional.of(new PlaceDetails(s.placeId(), s.title(), s.description(), "", s.lat(), s.lng(), name()));
    }

    private Optional<PlaceDetails> fromRow(Map<String, Object> row, double fallbackLat, double fallbackLng) {
        if (row == null || row.isEmpty() || row.containsKey("error")) {
            return Optional.empty();
        }
        Double lat = number(row.get("lat"));
        Double lng = number(row.get("lon"));
        double la = lat == null ? fallbackLat : lat;
        double lo = lng == null ? fallbackLng : lng;
        Map<String, Object> a = map(row.get("address"));
        String city = "";
        for (String key : List.of("city", "town", "village", "suburb", "county")) {
            if (!text(a.get(key)).isEmpty()) {
                city = text(a.get(key));
                break;
            }
        }
        String display = text(row.get("display_name"));
        String title = text(row.get("name"));
        return Optional.of(new PlaceDetails(pointId(la, lo), title.isEmpty() ? display.split(",")[0] : title, display, city, la, lo, name()));
    }

    @Override
    public Optional<DirectionsResult> directions(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode, boolean optimize) {
        String profile = switch (mode == null ? "driving" : mode.toLowerCase(Locale.ROOT)) {
            case "walking", "walk" -> "foot";
            case "bicycling", "bicycle", "bike" -> "bike";
            default -> "driving";
        };
        List<LatLng> all = new ArrayList<>();
        all.add(origin);
        if (waypoints != null) {
            all.addAll(waypoints);
        }
        all.add(destination);
        String coords = all.stream().map(p -> String.format(Locale.ROOT, "%.6f,%.6f", p.lng(), p.lat())).collect(Collectors.joining(";"));
        URIHolder uri = new URIHolder(UriComponentsBuilder.fromUriString(osrm + "/route/v1/" + profile + "/" + coords)
                .queryParam("overview", "full").queryParam("geometries", "polyline").queryParam("steps", "true"));
        Map<String, Object> answer = http.get().uri(uri.value()).retrieve().body(JSON);
        if (!"Ok".equals(text(map(answer).get("code")))) {
            return Optional.empty();
        }
        List<Object> routes = list(map(answer).get("routes"));
        if (routes.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> route = map(routes.get(0));
        List<RouteLeg> legs = new ArrayList<>();
        List<RouteStep> steps = new ArrayList<>();
        for (Object l : list(route.get("legs"))) {
            Map<String, Object> leg = map(l);
            legs.add(new RouteLeg(meters(leg.get("distance")), seconds(leg.get("duration"))));
            for (Object s : list(leg.get("steps"))) {
                Map<String, Object> step = map(s);
                Map<String, Object> man = map(step.get("maneuver"));
                String type = text(man.get("type"));
                String modifier = text(man.get("modifier"));
                steps.add(new RouteStep(instruction(type, modifier, text(step.get("name"))), maneuver(type, modifier),
                        meters(step.get("distance")), seconds(step.get("duration")), text(step.get("geometry"))));
            }
        }
        return Optional.of(new DirectionsResult(name(), meters(route.get("distance")), seconds(route.get("duration")),
                text(route.get("geometry")), legs, steps, List.of(), null, false));
    }

    private static String pointId(double lat, double lng) {
        return String.format(Locale.ROOT, "osm:%.6f,%.6f", lat, lng);
    }

    /** Words for an OSRM manoeuvre, in the same spirit as the Google instruction text. */
    static String instruction(String type, String modifier, String road) {
        String onto = road == null || road.isBlank() ? "" : " onto " + road;
        String mod = modifier == null ? "" : modifier.replace('_', ' ');
        return switch (type) {
            case "depart" -> "Head " + (mod.isEmpty() ? "out" : mod) + (road == null || road.isBlank() ? "" : " on " + road);
            case "arrive" -> "Arrive at your destination" + (mod.isEmpty() ? "" : ", on the " + mod);
            case "turn" -> "Turn " + mod + onto;
            case "new name", "continue" -> "Continue" + (mod.isEmpty() ? "" : " " + mod) + onto;
            case "merge" -> "Merge" + (mod.isEmpty() ? "" : " " + mod) + onto;
            case "on ramp", "off ramp" -> "Take the ramp" + onto;
            case "fork" -> "Keep " + (mod.isEmpty() ? "straight" : mod) + onto;
            case "end of road" -> "At the end of the road turn " + (mod.isEmpty() ? "ahead" : mod) + onto;
            case "roundabout", "rotary" -> "Enter the roundabout" + (road == null || road.isBlank() ? "" : " and exit onto " + road);
            case "roundabout turn" -> "At the roundabout turn " + mod + onto;
            default -> "Continue" + onto;
        };
    }

    static String maneuver(String type, String modifier) {
        String m = modifier == null ? "" : modifier.toUpperCase(Locale.ROOT).replace(' ', '_');
        return switch (type) {
            case "depart" -> "DEPART";
            case "arrive" -> "ARRIVE";
            case "roundabout", "rotary" -> "ROUNDABOUT";
            default -> m.isEmpty() ? "STRAIGHT" : "TURN_" + m;
        };
    }

    /** Builds the encoded URI once so the query values are escaped the same way every time. */
    private record URIHolder(UriComponentsBuilder builder) {
        java.net.URI value() {
            return builder.build().encode().toUri();
        }
    }
}
