package com.kamarguinho.milhacerta;

import android.content.Context;

import com.kamarguinho.milhacerta.core.Catalog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

/** Carrega o catálogo de pontos (cache → arquivo do app) e aplica os ajustes manuais. */
final class CatalogStore {
    private CatalogStore() {}

    static String aviso = "";

    static Catalog load(Context ctx) {
        Prefs p = new Prefs(ctx);
        Catalog c = null;
        String cached = p.catalogJson();
        if (cached != null) {
            try { c = parse(cached); } catch (JSONException ignored) { }
        }
        if (c == null) {
            try { c = parse(readAsset(ctx, "pontos.json")); }
            catch (Exception e) { c = new Catalog(); }
        }
        applyOverrides(c, p);
        return c;
    }

    /** Baixa a versão mais nova do catálogo (rodar fora da thread principal). */
    static String refresh(Context ctx) throws IOException, JSONException {
        Prefs p = new Prefs(ctx);
        String json = Http.get(p.catalogUrl(), null);
        Catalog c = parse(json); // valida antes de salvar
        p.setCatalogJson(json);
        return c.updated;
    }

    static Catalog parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        Catalog c = new Catalog();
        c.updated = o.optString("atualizado", "");
        aviso = o.optString("aviso", "");
        c.baseCurrency = o.optString("moedaBase", "BRL");
        JSONObject rates = o.optJSONObject("cambio");
        if (rates != null) {
            Iterator<String> it = rates.keys();
            while (it.hasNext()) {
                String k = it.next();
                c.rates.put(k.toUpperCase(), rates.getDouble(k));
            }
        }
        JSONArray contas = o.optJSONArray("contas");
        if (contas != null) for (int i = 0; i < contas.length(); i++) {
            JSONObject a = contas.getJSONObject(i);
            Catalog.Account acc = new Catalog.Account(a.getString("id"), a.optString("nome", a.getString("id")),
                    "banco".equals(a.optString("tipo")));
            acc.site = a.optString("site", "");
            JSONArray compra = a.optJSONArray("compra");
            if (compra != null) for (int j = 0; j < compra.length(); j++) {
                JSONObject b = compra.getJSONObject(j);
                acc.buy.add(new Catalog.BuyOption(b.optString("descricao", "Compra"),
                        b.getDouble("precoMilheiro"), b.optString("moeda", c.baseCurrency)));
            }
            c.accounts.put(acc.id, acc);
        }
        JSONArray tr = o.optJSONArray("transferencias");
        if (tr != null) for (int i = 0; i < tr.length(); i++) {
            JSONObject t = tr.getJSONObject(i);
            c.transfers.add(new Catalog.Transfer(t.getString("de"), t.getString("para"),
                    t.optDouble("proporcao", 1), t.optDouble("bonus", 0),
                    t.optString("validoAte", ""), t.optString("obs", "")));
        }
        return c;
    }

    static void applyOverrides(Catalog c, Prefs p) {
        for (Catalog.Account a : c.accounts.values()) {
            float v = p.priceOverride(a.id);
            if (v > 0) {
                a.buy.clear();
                String cur = p.priceCurrencyOverride(a.id);
                a.buy.add(new Catalog.BuyOption("Seu preço ajustado", v, cur == null ? c.baseCurrency : cur));
            }
        }
        for (Catalog.Transfer t : c.transfers) {
            float b = p.bonusOverride(t.from, t.to);
            if (b >= 0) {
                t.bonusPct = b;
                t.validUntil = p.validOverride(t.from, t.to);
            }
        }
    }

    private static String readAsset(Context ctx, String name) throws IOException {
        try (InputStream in = ctx.getAssets().open(name)) {
            byte[] buf = new byte[in.available()];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }
}
