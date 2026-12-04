package com.garbigo.collection.maps;

import java.util.List;

/**
 * Request and response shapes of the maps endpoints. Every polyline is a Google encoded polyline with five digits of
 * precision, whichever provider drew it, so one decoder in the apps handles both.
 */
public final class MapsDtos {

    private MapsDtos() {
    }

    public record LatLng(double lat, double lng) {
    }

    public record PlaceSuggestion(String placeId, String title, String subtitle, String description,
                                  Double lat, Double lng, String provider) {
    }

    public record PlaceSearchResponse(String provider, List<PlaceSuggestion> suggestions) {
    }

    public record PlaceDetails(String placeId, String name, String address, String city,
                               double lat, double lng, String provider) {
    }

    public record RouteStep(String instruction, String maneuver, int distanceMeters, int durationSeconds, String polyline) {
    }

    public record RouteLeg(int distanceMeters, int durationSeconds) {
    }

    public record NavigationLinks(String google, String waze, String apple, String geo) {
    }

    public record DirectionsResult(String provider, int distanceMeters, int durationSeconds, String polyline,
                                   List<RouteLeg> legs, List<RouteStep> steps, List<Integer> waypointOrder,
                                   NavigationLinks links, boolean estimated) {

        public DirectionsResult withLinks(NavigationLinks newLinks) {
            return new DirectionsResult(provider, distanceMeters, durationSeconds, polyline, legs, steps, waypointOrder,
                    newLinks, estimated);
        }
    }

    public record DirectionsRequest(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode, Boolean optimize) {
    }

    public record Stop(String id, String label, double lat, double lng) {
    }

    public record OptimizeRequest(LatLng origin, List<Stop> stops, Boolean returnToOrigin, String mode) {
    }

    public record OrderedStop(int order, String id, String label, double lat, double lng,
                              int legDistanceMeters, int legDurationSeconds) {
    }

    public record OptimizedRoute(String provider, List<OrderedStop> stops, DirectionsResult route) {
    }

    public record EtaResult(String requestId, String collectorId, boolean collectorLocationKnown, Integer distanceMeters,
                            Integer durationSeconds, String provider, LatLng collector, LatLng destination, String polyline) {
    }

    public record MapsStatus(boolean googleConfigured, String provider, boolean osmFallback, String country, String language) {
    }
}
