package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.NavigationLinks;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Deep links that open turn by turn navigation in the phone's own maps app. They need no API key. */
final class NavigationLinksBuilder {

    private NavigationLinksBuilder() {
    }

    static String point(LatLng p) {
        return String.format(Locale.ROOT, "%.6f,%.6f", p.lat(), p.lng());
    }

    static NavigationLinks build(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode) {
        String travel = switch (mode == null ? "driving" : mode.toLowerCase(Locale.ROOT)) {
            case "walking", "walk" -> "walking";
            case "bicycling", "bicycle", "bike" -> "bicycling";
            case "two_wheeler", "motorcycle" -> "two-wheeler";
            default -> "driving";
        };
        StringBuilder google = new StringBuilder("https://www.google.com/maps/dir/?api=1");
        if (origin != null) {
            google.append("&origin=").append(point(origin));
        }
        google.append("&destination=").append(point(destination)).append("&travelmode=").append(travel);
        if (waypoints != null && !waypoints.isEmpty()) {
            google.append("&waypoints=").append(waypoints.stream().map(NavigationLinksBuilder::point).collect(Collectors.joining("%7C")));
        }
        String dest = point(destination);
        String dirflg = travel.equals("walking") ? "w" : "d";
        return new NavigationLinks(
                google.toString(),
                "https://waze.com/ul?ll=" + dest + "&navigate=yes",
                "https://maps.apple.com/?daddr=" + dest + "&dirflg=" + dirflg,
                "geo:" + dest + "?q=" + dest);
    }
}
