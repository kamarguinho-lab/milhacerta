package com.kamarguinho.milhacerta;

import android.content.Context;
import android.content.SharedPreferences;

import com.kamarguinho.milhacerta.core.Catalog;

import java.util.HashMap;
import java.util.Map;

/** Configurações e dados salvos só no aparelho. */
final class Prefs {
    static final String DEFAULT_CATALOG_URL =
            "https://raw.githubusercontent.com/kamarguinho-lab/milhacerta/main/data/pontos.json";

    private final SharedPreferences sp;

    Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("milhacerta", Context.MODE_PRIVATE);
    }

    String apiKey() { return sp.getString("api_key", "").trim(); }
    void setApiKey(String v) { sp.edit().putString("api_key", v.trim()).apply(); }

    String serpKey() { return sp.getString("serp_key", "").trim(); }
    void setSerpKey(String v) { sp.edit().putString("serp_key", v.trim()).apply(); }

    /** Cache do preço em dinheiro (JSON) por rota/data/cabine/moeda, válido por 12 h. */
    String cashCache(String key) {
        long t = sp.getLong("cashT_" + key, 0);
        if (System.currentTimeMillis() - t > 12L * 3600 * 1000) return null;
        return sp.getString("cash_" + key, null);
    }
    void setCashCache(String key, String json) {
        sp.edit().putString("cash_" + key, json).putLong("cashT_" + key, System.currentTimeMillis()).apply();
    }

    String currency() { return sp.getString("currency", "BRL"); }
    void setCurrency(String v) { sp.edit().putString("currency", v).apply(); }

    String catalogUrl() { return sp.getString("catalog_url", DEFAULT_CATALOG_URL); }
    void setCatalogUrl(String v) { sp.edit().putString("catalog_url", v.trim().isEmpty() ? DEFAULT_CATALOG_URL : v.trim()).apply(); }

    String catalogJson() { return sp.getString("catalog_json", null); }
    void setCatalogJson(String v) { sp.edit().putString("catalog_json", v).apply(); }

    // Último formulário de busca
    String last(String key, String def) { return sp.getString("last_" + key, def); }
    void setLast(String key, String v) { sp.edit().putString("last_" + key, v).apply(); }

    // Carteira: saldo de cada programa/banco
    long balance(String id) { return sp.getLong("wallet_" + id, 0); }
    void setBalance(String id, long v) { sp.edit().putLong("wallet_" + id, Math.max(0, v)).apply(); }

    Map<String, Long> wallet(Catalog c) {
        Map<String, Long> m = new HashMap<>();
        for (String id : c.accounts.keySet()) {
            long b = balance(id);
            if (b > 0) m.put(id, b);
        }
        return m;
    }

    // Ajustes manuais de preço e bônus (sobrepõem o catálogo)
    float priceOverride(String id) { return sp.getFloat("price_" + id, -1f); }
    String priceCurrencyOverride(String id) { return sp.getString("pricecur_" + id, null); }
    void setPriceOverride(String id, float v, String cur) {
        SharedPreferences.Editor e = sp.edit();
        if (v < 0) { e.remove("price_" + id); e.remove("pricecur_" + id); }
        else { e.putFloat("price_" + id, v); e.putString("pricecur_" + id, cur); }
        e.apply();
    }

    float bonusOverride(String from, String to) { return sp.getFloat("bonus_" + from + "_" + to, -1f); }
    String validOverride(String from, String to) { return sp.getString("valid_" + from + "_" + to, null); }
    void setBonusOverride(String from, String to, float bonus, String validUntil) {
        SharedPreferences.Editor e = sp.edit();
        if (bonus < 0) { e.remove("bonus_" + from + "_" + to); e.remove("valid_" + from + "_" + to); }
        else { e.putFloat("bonus_" + from + "_" + to, bonus); e.putString("valid_" + from + "_" + to, validUntil == null ? "" : validUntil); }
        e.apply();
    }

    void clearOverrides() {
        SharedPreferences.Editor e = sp.edit();
        for (String k : sp.getAll().keySet()) {
            if (k.startsWith("price_") || k.startsWith("pricecur_") || k.startsWith("bonus_") || k.startsWith("valid_")) e.remove(k);
        }
        e.apply();
    }
}
