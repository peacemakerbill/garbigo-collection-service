package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.DirectionsResult;
import com.garbigo.collection.maps.MapsDtos.LatLng;
import com.garbigo.collection.maps.MapsDtos.PlaceDetails;
import com.garbigo.collection.maps.MapsDtos.PlaceSuggestion;

import java.util.List;
import java.util.Optional;

/** One source of places, addresses and routes. Implementations throw a RuntimeException when the provider fails. */
public interface MapsProvider {

    String name();

    boolean available();

    List<PlaceSuggestion> suggest(String query, LatLng bias, String sessionToken, int limit);

    Optional<PlaceDetails> details(String placeId, String sessionToken);

    Optional<PlaceDetails> reverse(LatLng point);

    Optional<PlaceDetails> forward(String address);

    /**
     * Drives, walks or cycles from origin through the waypoints, in the order given, to the destination. With optimize
     * set a provider that can may reorder the waypoints and report the order it chose in waypointOrder.
     */
    Optional<DirectionsResult> directions(LatLng origin, LatLng destination, List<LatLng> waypoints, String mode, boolean optimize);
}
