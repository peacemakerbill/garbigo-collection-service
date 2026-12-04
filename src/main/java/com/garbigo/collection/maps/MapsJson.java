package com.garbigo.collection.maps;

import java.util.List;
import java.util.Map;

/** Small helpers for reading the untyped Map and List trees the providers answer with. */
final class MapsJson {

    private MapsJson() {
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object value) {
        return value instanceof List<?> l ? (List<Object>) l : List.of();
    }

    static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static Double number(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** Reads a Google duration such as "1234s" or "12.5s" as whole seconds. */
    static int seconds(Object value) {
        String s = text(value).trim();
        if (s.endsWith("s")) {
            s = s.substring(0, s.length() - 1);
        }
        Double d = number(s);
        return d == null ? 0 : (int) Math.round(d);
    }

    static int meters(Object value) {
        Double d = number(value);
        return d == null ? 0 : (int) Math.round(d);
    }
}
