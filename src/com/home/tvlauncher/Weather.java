package com.home.tvlauncher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Current weather from Open-Meteo (free, no account or API key). Call off the main thread. */
final class Weather {
    private Weather() {}

    /** A weather answer is about 1 KB; more than this is refused instead of read into memory. */
    private static final int MAX_ANSWER = 256 * 1024;

    /** Returns display text, or "" if the city is empty. Throws on network errors. */
    static String fetch(String city, String units) throws Exception {
        if (city == null || city.isEmpty()) return "";
        JSONObject g = json("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name="
                + URLEncoder.encode(city, "UTF-8"));
        JSONArray r = g.optJSONArray("results");
        if (r == null || r.length() == 0) return "City not found: " + city;
        JSONObject p = r.getJSONObject(0);
        return fetchAt(p.getDouble("latitude"), p.getDouble("longitude"), p.optString("name", city), units);
    }

    /** Weather for coordinates (rounded to ~1 km before sending). {@code name} may be null. */
    static String fetchAt(double lat, double lon, String name, String units) throws Exception {
        lat = Math.round(lat * 100) / 100.0;
        lon = Math.round(lon * 100) / 100.0;
        String unitParam = "fahrenheit".equalsIgnoreCase(units) ? "&temperature_unit=fahrenheit" : "";
        JSONObject w = json("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,weather_code,is_day&timezone=auto" + unitParam);
        JSONObject cur = w.getJSONObject("current");
        long t = Math.round(cur.getDouble("temperature_2m"));
        int code = cur.optInt("weather_code", 0);
        boolean day = cur.optInt("is_day", 1) == 1;
        String s = icon(code, day) + "  " + t + "°  ·  " + describe(code);
        return name == null || name.isEmpty() ? s : s + "  ·  " + name;
    }

    private static JSONObject json(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            long deadline = System.currentTimeMillis() + 20_000; // a server dripping bytes can't hold the thread for long
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > MAX_ANSWER) throw new java.io.IOException("weather answer too big");
                if (System.currentTimeMillis() > deadline) throw new java.io.IOException("weather answer too slow");
                out.write(buf, 0, n);
            }
            String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
            if (NotesLink.tooDeep(text)) throw new java.io.IOException("weather answer nested too deeply");
            return new JSONObject(text);
        } finally {
            c.disconnect();
        }
    }

    static String icon(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code <= 2) return day ? "⛅" : "☁️";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "🌨️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code >= 85 && code <= 86) return "🌨️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }

    static String describe(int code) {
        if (code == 0) return "Clear";
        if (code == 1) return "Mostly clear";
        if (code == 2) return "Partly cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 85 && code <= 86) return "Snow showers";
        if (code >= 95) return "Thunderstorm";
        return "—";
    }
}
