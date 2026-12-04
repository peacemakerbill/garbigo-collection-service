package com.garbigo.collection.maps;

import com.garbigo.collection.maps.MapsDtos.LatLng;

import java.util.List;

/** Google encoded polyline format, five digits of precision. */
final class Polylines {

    private Polylines() {
    }

    static String encode(List<LatLng> points) {
        StringBuilder out = new StringBuilder();
        long prevLat = 0;
        long prevLng = 0;
        for (LatLng p : points) {
            long lat = Math.round(p.lat() * 1e5);
            long lng = Math.round(p.lng() * 1e5);
            write(lat - prevLat, out);
            write(lng - prevLng, out);
            prevLat = lat;
            prevLng = lng;
        }
        return out.toString();
    }

    private static void write(long value, StringBuilder out) {
        long v = value < 0 ? ~(value << 1) : value << 1;
        while (v >= 0x20) {
            out.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        out.append((char) (v + 63));
    }
}
