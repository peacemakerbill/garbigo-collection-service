package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.Stop;

import java.util.ArrayList;
import java.util.List;

/**
 * Orders stops without any provider: nearest neighbour from the start, then 2-opt swaps until no swap shortens the
 * trip. It works on straight line distance, so it is a good ordering for a day of pickups, not a road exact one.
 */
final class RouteOptimizer {

    private static final double EARTH_RADIUS_M = 6_371_000.0;

    private RouteOptimizer() {
    }

    static double haversine(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1.0, Math.sqrt(a)));
    }

    static double distance(LatLng a, LatLng b) {
        return haversine(a.lat(), a.lng(), b.lat(), b.lng());
    }

    /** Returns the indexes of stops in visiting order. */
    static List<Integer> order(LatLng start, List<Stop> stops, boolean returnToStart) {
        int n = stops.size();
        List<Integer> route = new ArrayList<>();
        boolean[] used = new boolean[n];
        double curLat = start.lat();
        double curLng = start.lng();
        for (int k = 0; k < n; k++) {
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) {
                if (used[i]) {
                    continue;
                }
                double d = haversine(curLat, curLng, stops.get(i).lat(), stops.get(i).lng());
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
            used[best] = true;
            route.add(best);
            curLat = stops.get(best).lat();
            curLng = stops.get(best).lng();
        }
        boolean improved = true;
        int guard = 0;
        while (improved && guard++ < 200) {
            improved = false;
            for (int i = 0; i < n - 1; i++) {
                for (int j = i + 1; j < n; j++) {
                    double before = edge(start, stops, route, i - 1, i) + (j + 1 < n ? edge(start, stops, route, j, j + 1) : tail(start, stops, route, j, returnToStart));
                    double after = edge(start, stops, route, i - 1, j) + (j + 1 < n ? edgeBetween(stops, route.get(i), route.get(j + 1)) : tailFrom(start, stops, route.get(i), returnToStart));
                    if (after + 1e-6 < before) {
                        reverse(route, i, j);
                        improved = true;
                    }
                }
            }
        }
        return route;
    }

    /** Distance from the stop before position i (the start when i is 0) to the stop at position to. */
    private static double edge(LatLng start, List<Stop> stops, List<Integer> route, int fromPos, int toPos) {
        Stop to = stops.get(route.get(toPos));
        if (fromPos < 0) {
            return haversine(start.lat(), start.lng(), to.lat(), to.lng());
        }
        Stop from = stops.get(route.get(fromPos));
        return haversine(from.lat(), from.lng(), to.lat(), to.lng());
    }

    private static double edgeBetween(List<Stop> stops, int a, int b) {
        return haversine(stops.get(a).lat(), stops.get(a).lng(), stops.get(b).lat(), stops.get(b).lng());
    }

    private static double tail(LatLng start, List<Stop> stops, List<Integer> route, int pos, boolean returnToStart) {
        return tailFrom(start, stops, route.get(pos), returnToStart);
    }

    private static double tailFrom(LatLng start, List<Stop> stops, int stopIndex, boolean returnToStart) {
        return returnToStart ? haversine(stops.get(stopIndex).lat(), stops.get(stopIndex).lng(), start.lat(), start.lng()) : 0.0;
    }

    private static void reverse(List<Integer> route, int from, int to) {
        while (from < to) {
            Integer tmp = route.get(from);
            route.set(from, route.get(to));
            route.set(to, tmp);
            from++;
            to--;
        }
    }
}
