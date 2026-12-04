package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.PlaceDetails;
import com.garbigo.collection.maps.MapsDtos.PlaceSuggestion;
import com.garbigo.collection.maps.MapsDtos.RouteLeg;
import com.garbigo.collection.maps.MapsDtos.RouteStep;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static com.garbigo.collection.maps.MapsJson.list;
import static com.garbigo.collection.maps.MapsJson.map;
import static com.garbigo.collection.maps.MapsJson.meters;
import static com.garbigo.collection.maps.MapsJson.number;
import static com.garbigo.collection.maps.MapsJson.seconds;
import static com.garbigo.collection.maps.MapsJson.text;

/**
 * Google Maps Platform: Places (New) for search and details, Geocoding for addresses and coordinates, Routes for
 * directions and waypoint optimisation. The key is read from GOOGLE_MAPS_API_KEY and never leaves this service.
 * Enable "Places API (New)", "Geocoding API" and "Routes API" for the key in the Google Cloud console.
 */
@Slf4j
@Component
public class GoogleMapsClient implements MapsProvider {

    private static final String PLACES = "https://places.googleapis.com/v1";
    private static final String GEOCODE = "https://maps.googleapis.com/maps/api/geocode/json";
    private static final String ROUTES = "https://routes.googleapis.com/directions/v2:computeRoutes";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final String apiKey;
    private final String language;
    private final String country;
    private final RestClient http;

    public GoogleMapsClient(@Value("${maps.google.api-key:}") String apiKey,
                            @Value("${maps.language:en}") String language,
                            @Value("${maps.country:ke}") String country,
                            @Value("${maps.timeout-seconds:8}") int timeoutSeconds) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.language = language;
        this.country = country == null ? "" : country.trim().toLowerCase(Locale.ROOT);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String name() {
        return "google";
    }

    @Override
    public boolean available() {
        return !apiKey.isEmpty();
    }

    @Override
    public List<PlaceSuggestion> suggest(String query, LatLng bias, String sessionToken, int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("input", query);
        body.put("languageCode", language);
        if (!country.isEmpty()) {
            body.put("includedRegionCodes", List.of(country));
        }
        if (sessionToken != null && !sessionToken.isBlank()) {
            body.put("sessionToken", sessionToken);
        }
        if (bias != null) {
            body.put("locationBias", Map.of("circle", Map.of(
                    "center", Map.of("latitude", bias.lat(), "longitude", bias.lng()),
                    "radius", 50000.0)));
        }
        Map<String, Object> answer = http.post().uri(PLACES + "/places:autocomplete")
                .header("X-Goog-Api-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve().body(JSON);
        List<PlaceSuggestion> out = new ArrayList<>();
        for (Object item : list(map(answer).get("suggestions"))) {
            Map<String, Object> p = map(map(item).get("placePrediction"));
            if (p.isEmpty()) {
                continue;
            }
            Map<String, Object> structured = map(p.get("structuredFormat"));
            String full = text(map(p.get("text")).get("text"));
            String title = text(map(structured.get("mainText")).get("text"));
            String subtitle = text(map(structured.get("secondaryText")).get("text"));
            out.add(new PlaceSuggestion(text(p.get("placeId")), title.isEmpty() ? full : title, subtitle, full, null, null, name()));
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    @Override
    public Optional<PlaceDetails> details(String placeId, String sessionToken) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(PLACES + "/places/" + placeId).queryParam("languageCode", language);
        if (sessionToken != null && !sessionToken.isBlank()) {
            uri.queryParam("sessionToken", sessionToken);
        }
        Map<String, Object> p = http.get().uri(uri.build().toUri())
                .header("X-Goog-Api-Key", apiKey)
                .header("X-Goog-FieldMask", "id,displayName,formattedAddress,location,addressComponents")
                .retrieve().body(JSON);
        Map<String, Object> loc = map(map(p).get("location"));
        Double lat = number(loc.get("latitude"));
        Double lng = number(loc.get("longitude"));
        if (lat == null || lng == null) {
            return Optional.empty();
        }
        String city = "";
        for (Object c : list(map(p).get("addressComponents"))) {
            Map<String, Object> comp = map(c);
            if (list(comp.get("types")).contains("locality")) {
                city = text(comp.get("longText"));
                break;
            }
        }
        return Optional.of(new PlaceDetails(text(map(p).get("id")), text(map(map(p).get("displayName")).get("text")),
                text(map(p).get("formattedAddress")), city, lat, lng, name()));
    }

    @Override
    public Optional<PlaceDetails> reverse(LatLng point) {
        return geocode(UriComponentsBuilder.fromUriString(GEOCODE)
                .queryParam("latlng", NavigationLinksBuilder.point(point)));
    }

    @Override
    public Optional<PlaceDetails> forward(String address) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(GEOCODE).queryParam("address", address);
        if (!country.isEmpty()) {
            uri.queryParam("components", "country:" + country);
        }
        return geocode(uri);
    }

    private Optional<PlaceDetails> geocode(UriComponentsBuilder uri) {
        uri.queryParam("language", language).queryParam("key", apiKey);
        Map<String, Object> answer = http.get().uri(uri.build().encode().toUri()).retrieve().body(JSON);
        String status = text(map(answer).get("status"));
        if ("ZERO_RESULTS".equals(status)) {
            return Optional.empty();
        }
        if (!"OK".equals(status)) {
            throw new IllegalStateException("Google Geocoding answered " + status + ": " + text(map(answer).get("error_message")));
        }
        List<Object> results = list(map(answer).get("results"));
        if (results.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = map(results.get(0));
        Map<String, Object> loc = map(map(r.get("geometry")).get("location"));
        Double lat = number(loc.get("lat"));
        Double lng = number(loc.get("lng"));
        if (lat == null || lng == null) {
            return Optional.empty();
        }
        String city = "";
        for (Object c : list(r.get("address_components"))) {
            Map<String, Object> comp = map(c);
            if (list(comp.get("types")).contains("locality")) {
                city = text(comp.get("long_name"));
                break;
            }
        }
        String address = text(r.get("formatted_address"));
        return Optional.of(new PlaceDetails(text(r.get("place_id")), address.split(",")[0], address, city, lat, lng, name()));
    }

    @Override
    public Optional<DirectionsResult> directions(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode, boolean optimize) {
        String travelMode = switch (mode == null ? "driving" : mode.toLowerCase(Locale.ROOT)) {
            case "walking", "walk" -> "WALK";
            case "bicycling", "bicycle", "bike" -> "BICYCLE";
            case "two_wheeler", "motorcycle" -> "TWO_WHEELER";
            default -> "DRIVE";
        };
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("origin", waypoint(origin));
        body.put("destination", waypoint(destination));
        if (waypoints != null && !waypoints.isEmpty()) {
            List<Object> via = new ArrayList<>();
            for (LatLng w : waypoints) {
                via.add(waypoint(w));
            }
            body.put("intermediates", via);
            if (optimize) {
                body.put("optimizeWaypointOrder", true);
            }
        }
        body.put("travelMode", travelMode);
        // Live traffic is only offered for driving, and cannot be combined with waypoint optimisation.
        if (travelMode.equals("DRIVE") && !(optimize && waypoints != null && !waypoints.isEmpty())) {
            body.put("routingPreference", "TRAFFIC_AWARE");
        }
        body.put("languageCode", language);
        body.put("units", "METRIC");
        Map<String, Object> answer = http.post().uri(ROUTES)
                .header("X-Goog-Api-Key", apiKey)
                .header("X-Goog-FieldMask", String.join(",",
                        "routes.duration", "routes.distanceMeters", "routes.polyline.encodedPolyline",
                        "routes.optimizedIntermediateWaypointIndex", "routes.legs.distanceMeters", "routes.legs.duration",
                        "routes.legs.steps.distanceMeters", "routes.legs.steps.staticDuration",
                        "routes.legs.steps.polyline.encodedPolyline", "routes.legs.steps.navigationInstruction"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve().body(JSON);
        List<Object> routes = list(map(answer).get("routes"));
        if (routes.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> route = map(routes.get(0));
        List<RouteLeg> legs = new ArrayList<>();
        List<RouteStep> steps = new ArrayList<>();
        for (Object l : list(route.get("legs"))) {
            Map<String, Object> leg = map(l);
            legs.add(new RouteLeg(meters(leg.get("distanceMeters")), seconds(leg.get("duration"))));
            for (Object s : list(leg.get("steps"))) {
                Map<String, Object> step = map(s);
                Map<String, Object> nav = map(step.get("navigationInstruction"));
                steps.add(new RouteStep(text(nav.get("instructions")), text(nav.get("maneuver")), meters(step.get("distanceMeters")),
                        seconds(step.get("staticDuration")), text(map(step.get("polyline")).get("encodedPolyline"))));
            }
        }
        List<Integer> order = new ArrayList<>();
        for (Object o : list(route.get("optimizedIntermediateWaypointIndex"))) {
            Double d = number(o);
            if (d != null) {
                order.add(d.intValue());
            }
        }
        return Optional.of(new DirectionsResult(name(), meters(route.get("distanceMeters")), seconds(route.get("duration")),
                text(map(route.get("polyline")).get("encodedPolyline")), legs, steps, order, null, false));
    }

    private static Map<String, Object> waypoint(LatLng p) {
        return Map.of("location", Map.of("latLng", Map.of("latitude", p.lat(), "longitude", p.lng())));
    }
}
