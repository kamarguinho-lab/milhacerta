package com.kamarguinho.milhacerta;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Cliente da API de parceiros do seats.aero (busca em cache, conta Pro). */
final class SeatsAeroClient {
    static final String BASE = "https://seats.aero/partnerapi";

    private final String apiKey;

    SeatsAeroClient(String apiKey) { this.apiKey = apiKey; }

    /** Uma cabine disponível num dia/rota/programa. */
    static class Result {
        String availabilityId;
        String date;
        String source;
        String origin, destination;
        char cabin;             // Y, W, J, F
        long miles;
        int seats;
        String airlines;
        boolean direct;
        String updatedAt;
        double costBase = Double.NaN; // preenchido depois com a calculadora
    }

    static String cabinName(char c) {
        switch (c) {
            case 'Y': return "Econômica";
            case 'W': return "Premium Economy";
            case 'J': return "Executiva";
            case 'F': return "Primeira";
            default: return String.valueOf(c);
        }
    }

    static String cabinParam(char c) {
        switch (c) {
            case 'Y': return "economy";
            case 'W': return "premium";
            case 'J': return "business";
            case 'F': return "first";
            default: return "";
        }
    }

    /**
     * @param cabins cabines desejadas (ex.: "J" ou "YWJF")
     */
    List<Result> search(String origins, String destinations, String start, String end,
                        String cabins, boolean onlyDirect) throws Exception {
        StringBuilder cab = new StringBuilder();
        for (char c : cabins.toCharArray()) {
            if (cab.length() > 0) cab.append(',');
            cab.append(cabinParam(c));
        }
        String url = BASE + "/search?origin_airport=" + enc(origins)
                + "&destination_airport=" + enc(destinations)
                + "&start_date=" + enc(start) + "&end_date=" + enc(end)
                + "&cabins=" + enc(cab.toString())
                + "&order_by=lowest_mileage&take=500"
                + (onlyDirect ? "&only_direct_flights=true" : "");

        List<Result> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String next = url;
        int pages = 0;
        while (next != null && pages++ < 4) {
            JSONObject o = new JSONObject(Http.get(next, Collections.singletonMap("Partner-Authorization", apiKey)));
            JSONArray data = o.optJSONArray("data");
            if (data != null) for (int i = 0; i < data.length(); i++) {
                JSONObject a = data.getJSONObject(i);
                String id = a.optString("ID");
                if (!seen.add(id)) continue;
                for (char c : cabins.toCharArray()) {
                    if (!a.optBoolean(c + "Available", false)) continue;
                    long miles = parseLong(a.opt(c + "MileageCost"));
                    if (miles <= 0) continue;
                    Result r = new Result();
                    r.availabilityId = id;
                    r.date = a.optString("Date");
                    r.source = a.optString("Source");
                    JSONObject route = a.optJSONObject("Route");
                    r.origin = route != null ? route.optString("OriginAirport") : "";
                    r.destination = route != null ? route.optString("DestinationAirport") : "";
                    r.cabin = c;
                    r.miles = miles;
                    r.seats = (int) parseLong(a.opt(c + "RemainingSeats"));
                    r.airlines = a.optString(c + "Airlines", "");
                    r.direct = a.optBoolean(c + "Direct", false);
                    r.updatedAt = a.optString("UpdatedAt", "");
                    out.add(r);
                }
            }
            String more = o.optString("moreURL", "");
            if (o.optBoolean("hasMore", false) && !more.isEmpty()) {
                next = more.startsWith("http") ? more : "https://seats.aero" + more;
            } else if (o.optBoolean("hasMore", false) && !o.optString("cursor", "").isEmpty()) {
                next = url + "&cursor=" + enc(o.optString("cursor")) + "&skip=" + seen.size();
            } else {
                next = null;
            }
        }
        return out;
    }

    /** Voos detalhados (com taxas) de uma disponibilidade. */
    JSONObject trips(String availabilityId) throws Exception {
        return new JSONObject(Http.get(BASE + "/trips/" + enc(availabilityId),
                Collections.singletonMap("Partner-Authorization", apiKey)));
    }

    static long parseLong(Object v) {
        if (v == null || v == JSONObject.NULL) return 0;
        if (v instanceof Number) return ((Number) v).longValue();
        try { return Long.parseLong(v.toString().replaceAll("[^0-9]", "")); }
        catch (NumberFormatException e) { return 0; }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); }
        catch (Exception e) { return s; }
    }
}
