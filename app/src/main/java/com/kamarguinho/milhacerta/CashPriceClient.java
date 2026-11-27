package com.kamarguinho.milhacerta;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Preço em dinheiro pelo Google Flights, via SerpApi (plano grátis: 250 buscas/mês).
 * O resultado fica em cache no celular por 12 h para economizar a cota.
 */
final class CashPriceClient {

    static class Quote {
        double price = Double.NaN;   // menor preço por pessoa, só ida
        String currency;
        String airline = "";
        int stops;
        int durationMin;
        String url = "";             // link do Google Flights para conferir/comprar
        double typicalLow = Double.NaN, typicalHigh = Double.NaN;
        String priceLevel = "";
    }

    static String cacheKey(String o, String d, String date, char cabin, String cur) {
        return o + "_" + d + "_" + date + "_" + cabin + "_" + cur;
    }

    static int travelClass(char c) {
        switch (c) {
            case 'W': return 2;
            case 'J': return 3;
            case 'F': return 4;
            default: return 1;
        }
    }

    /** Busca (ou lê do cache). Rodar fora da thread principal. */
    static Quote get(Prefs prefs, String origin, String dest, String date, char cabin) throws Exception {
        String cur = prefs.currency();
        String key = cacheKey(origin, dest, date, cabin, cur);
        String json = prefs.cashCache(key);
        if (json == null) {
            String url = "https://serpapi.com/search.json?engine=google_flights"
                    + "&departure_id=" + enc(origin) + "&arrival_id=" + enc(dest)
                    + "&outbound_date=" + enc(date) + "&type=2"
                    + "&travel_class=" + travelClass(cabin)
                    + "&currency=" + enc(cur) + "&hl=pt&adults=1"
                    + "&api_key=" + enc(prefs.serpKey());
            json = Http.get(url, null);
            JSONObject test = new JSONObject(json);
            if (test.has("error") && !test.optString("error").toLowerCase().contains("no results")) {
                throw new Exception(test.optString("error"));
            }
            prefs.setCashCache(key, json);
        }
        return parse(new JSONObject(json), cur);
    }

    static Quote parse(JSONObject o, String cur) {
        Quote q = new Quote();
        q.currency = cur;
        JSONObject meta = o.optJSONObject("search_metadata");
        if (meta != null) q.url = meta.optString("google_flights_url", "");
        for (String list : new String[]{"best_flights", "other_flights"}) {
            JSONArray arr = o.optJSONArray(list);
            if (arr == null) continue;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject f = arr.optJSONObject(i);
                if (f == null || !f.has("price")) continue;
                double p = f.optDouble("price", Double.NaN);
                if (Double.isNaN(p) || p <= 0) continue;
                if (Double.isNaN(q.price) || p < q.price) {
                    q.price = p;
                    q.durationMin = f.optInt("total_duration", 0);
                    JSONArray legs = f.optJSONArray("flights");
                    q.stops = legs == null ? 0 : Math.max(0, legs.length() - 1);
                    StringBuilder al = new StringBuilder();
                    if (legs != null) for (int j = 0; j < legs.length(); j++) {
                        String a = legs.optJSONObject(j) == null ? "" : legs.optJSONObject(j).optString("airline");
                        if (!a.isEmpty() && al.indexOf(a) < 0) { if (al.length() > 0) al.append(", "); al.append(a); }
                    }
                    q.airline = al.toString();
                }
            }
        }
        JSONObject ins = o.optJSONObject("price_insights");
        if (ins != null) {
            if (Double.isNaN(q.price) && ins.has("lowest_price")) q.price = ins.optDouble("lowest_price");
            q.priceLevel = ins.optString("price_level", "");
            JSONArray range = ins.optJSONArray("typical_price_range");
            if (range != null && range.length() == 2) {
                q.typicalLow = range.optDouble(0);
                q.typicalHigh = range.optDouble(1);
            }
        }
        return q;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); } catch (Exception e) { return s; }
    }
}
