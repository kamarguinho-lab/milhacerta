package com.kamarguinho.milhacerta;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.kamarguinho.milhacerta.core.Catalog;
import com.kamarguinho.milhacerta.core.PointsCalculator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Detalhe de uma opção: plano de compra de pontos, caminhos possíveis e voos. */
public class DetailActivity extends AppCompatActivity {

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout flightsBox;
    private TextView taxesView;
    private Catalog catalog;
    private Prefs prefs;
    private double planCostBase;
    private TextView totalView;
    private double cashBase = Double.NaN;
    private long miles;
    private double lastTaxesBase = Double.NaN;
    private String lastTaxesText = null;
    private String cashSource = "";
    private TextView cashView;
    private MaterialButton cashLink;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        catalog = CatalogStore.load(this);

        Intent in = getIntent();
        String id = in.getStringExtra("id");
        String source = in.getStringExtra("source");
        miles = in.getLongExtra("miles", 0);
        cashBase = in.getDoubleExtra("cashBase", Double.NaN);
        if (!Double.isNaN(cashBase)) cashSource = " (seu valor)";
        char cabin = in.getStringExtra("cabin").charAt(0);
        String cur = prefs.currency();
        String today = MainActivity.ISO.format(new Date());

        ScrollView sv = new ScrollView(this);
        LinearLayout col = Ui.column(this);
        sv.addView(col);
        setContentView(sv);

        col.addView(Ui.text(this, in.getStringExtra("route") + " · " + MainActivity.br(in.getStringExtra("date")), 20, true));
        col.addView(Ui.text(this, catalog.nameOf(source) + " · " + SeatsAeroClient.cabinName(cabin)
                + (in.getIntExtra("seats", 0) > 0 ? " · " + in.getIntExtra("seats", 0) + " assento(s)" : ""), 15, false));
        TextView milesTv = Ui.text(this, PointsCalculator.fmt(miles) + " milhas por pessoa", 22, true);
        milesTv.setTextColor(getColor(R.color.brand));
        col.addView(milesTv);
        taxesView = Ui.text(this, "Taxas: carregando…", 14, false);
        col.addView(taxesView);

        // Preço em dinheiro (Google Flights)
        cashView = Ui.text(this, "", 14, false);
        col.addView(cashView);
        cashLink = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        cashLink.setText("Ver preço em dinheiro no Google Flights");
        cashLink.setVisibility(android.view.View.GONE);
        col.addView(cashLink);

        // Plano
        PointsCalculator.Plan plan = PointsCalculator.plan(catalog, source, miles, prefs.wallet(catalog), today);
        planCostBase = plan.costBase;
        col.addView(Ui.header(this, "Melhor forma de conseguir as milhas"));
        if (plan.steps.isEmpty()) col.addView(Ui.text(this, "—", 14, false));
        int n = 1;
        for (String s : plan.steps) col.addView(Ui.text(this, (n++) + ". " + s, 15, false));
        totalView = Ui.text(this, "", 17, true);
        totalView.setTextColor(getColor(R.color.accent));
        col.addView(totalView);
        updateTotal(Double.NaN, null);
        if (plan.bestPath != null) {
            col.addView(Ui.text(this, "Via: " + plan.bestPath.title + " (" + plan.bestPath.detail + ")", 13, false));
            addSiteButton(col, plan.bestPath.buyFrom);
            if (plan.bestPath.transfer != null) {
                if (plan.bestPath.transfer.note != null && !plan.bestPath.transfer.note.isEmpty()) {
                    col.addView(Ui.text(this, "Dica: " + plan.bestPath.transfer.note, 13, false));
                }
                col.addView(Ui.text(this, "Antes de transferir, cadastre-se na promoção de bônus (se houver) e confirme que o assento ainda está disponível.", 13, false));
            }
        }

        // Todos os caminhos
        if (!plan.allPaths.isEmpty()) {
            col.addView(Ui.header(this, "Comparar caminhos (custo do milheiro)"));
            for (PointsCalculator.PathOption p : plan.allPaths) {
                double per1000 = p.costPerMileBase * 1000;
                double total = p.costPerMileBase * miles;
                col.addView(Ui.text(this, "• " + p.title + "\n   " + Money.fromBase(catalog, per1000, cur) + " por 1.000 milhas · "
                        + "≈ " + Money.fromBase(catalog, total, cur) + " para esta passagem\n   " + p.detail, 14, false));
            }
        }
        col.addView(Ui.text(this, "⚠ " + (CatalogStore.aviso.isEmpty() ? "Preços de referência." : CatalogStore.aviso)
                + (catalog.updated.isEmpty() ? "" : " (catálogo de " + MainActivity.br(catalog.updated) + ")"), 12, false));
        MaterialButton edit = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        edit.setText("Ajustar preços e bônus");
        edit.setOnClickListener(v -> startActivity(new Intent(this, PricesActivity.class)));
        col.addView(edit);

        // Voos
        col.addView(Ui.header(this, "Voos"));
        flightsBox = new LinearLayout(this);
        flightsBox.setOrientation(LinearLayout.VERTICAL);
        flightsBox.addView(Ui.text(this, "Carregando voos…", 14, false));
        col.addView(flightsBox);

        MaterialButton open = new MaterialButton(this);
        open.setText("Ver no seats.aero");
        open.setOnClickListener(v -> openUrl("https://seats.aero/i/" + id));
        col.addView(open);

        loadTrips(id, cabin);
        loadCash(in.getStringExtra("origin"), in.getStringExtra("destination"), in.getStringExtra("date"), cabin);
    }

    private void loadCash(String origin, String dest, String date, char cabin) {
        if (prefs.serpKey().isEmpty() || origin == null || dest == null) {
            cashView.setText(Double.isNaN(cashBase)
                    ? "Preço em dinheiro: coloque a chave grátis do SerpApi em Configurações para buscar automático, ou digite o valor na busca."
                    : "");
            return;
        }
        cashView.setText("Buscando preço em dinheiro no Google Flights…");
        io.execute(() -> {
            try {
                CashPriceClient.Quote q = CashPriceClient.get(prefs, origin, dest, date, cabin);
                main.post(() -> showCash(q));
            } catch (Exception e) {
                main.post(() -> cashView.setText("Preço em dinheiro indisponível: " + e.getMessage()));
            }
        });
    }

    private void showCash(CashPriceClient.Quote q) {
        if (!q.url.isEmpty()) {
            cashLink.setVisibility(android.view.View.VISIBLE);
            cashLink.setOnClickListener(v -> openUrl(q.url));
        }
        if (Double.isNaN(q.price)) {
            cashView.setText("Google Flights não mostrou preço para esta data e cabine.");
            return;
        }
        double base = catalog.toBase(q.price, q.currency);
        StringBuilder sb = new StringBuilder("Em dinheiro (Google Flights, só ida): ")
                .append(Money.amount(q.price, q.currency));
        if (!q.airline.isEmpty()) sb.append(" · ").append(q.airline);
        sb.append(q.stops == 0 ? " · direto" : " · " + q.stops + " conexão(ões)");
        if (!Double.isNaN(q.typicalLow)) {
            sb.append("\nFaixa normal: ").append(Money.amount(q.typicalLow, q.currency))
              .append(" a ").append(Money.amount(q.typicalHigh, q.currency));
        }
        cashView.setText(sb);
        if (!Double.isNaN(base)) {
            cashBase = base;
            cashSource = " (Google Flights)";
            updateTotal(lastTaxesBase, lastTaxesText);
        }
    }

    private void addSiteButton(LinearLayout col, Catalog.Account acc) {
        if (acc == null || acc.site == null || acc.site.isEmpty()) return;
        MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText("Abrir site da " + acc.name);
        b.setOnClickListener(v -> openUrl(acc.site));
        col.addView(b);
    }

    private void updateTotal(double taxesBase, String taxesText) {
        lastTaxesBase = taxesBase;
        lastTaxesText = taxesText;
        String cur = prefs.currency();
        StringBuilder sb = new StringBuilder();
        if (Double.isNaN(planCostBase)) sb.append("Custo de compra: sem preço cadastrado");
        else if (planCostBase == 0) sb.append("Custo de compra: ").append(Money.amount(0, cur)).append(" (você já tem os pontos)");
        else sb.append("Custo de compra: ").append(Money.fromBase(catalog, planCostBase, cur));
        if (taxesText != null) {
            sb.append("\n+ taxas ").append(taxesText);
            if (!Double.isNaN(planCostBase) && !Double.isNaN(taxesBase)) {
                sb.append("\n= Total ≈ ").append(Money.fromBase(catalog, planCostBase + taxesBase, cur)).append(" por pessoa");
            }
        }
        if (!Double.isNaN(cashBase)) {
            sb.append("\n\nPreço em dinheiro").append(cashSource).append(": ").append(Money.fromBase(catalog, cashBase, cur));
            double tx = Double.isNaN(taxesBase) ? 0 : taxesBase;
            if (!Double.isNaN(planCostBase)) {
                double save = cashBase - planCostBase - tx;
                int pct = (int) Math.round(save / cashBase * 100);
                sb.append(save > 0
                        ? "\nEconomia: " + Money.fromBase(catalog, save, cur) + " (" + pct + "%)" + (Double.isNaN(taxesBase) ? " antes das taxas" : "")
                        : "\nCom milhas sai mais caro que em dinheiro");
            }
            if (miles > 0) {
                double per1000 = (cashBase - tx) / miles * 1000;
                sb.append("\nNesta emissão, cada 1.000 milhas valem ≈ ").append(Money.fromBase(catalog, per1000, cur));
            }
        }
        totalView.setText(sb);
    }

    private void loadTrips(String id, char cabin) {
        String key = prefs.apiKey();
        String cabinWord = SeatsAeroClient.cabinParam(cabin);
        io.execute(() -> {
            try {
                JSONObject o = new SeatsAeroClient(key).trips(id);
                main.post(() -> showTrips(o, cabinWord));
            } catch (Exception e) {
                main.post(() -> {
                    flightsBox.removeAllViews();
                    flightsBox.addView(Ui.text(this, "Não foi possível carregar os voos: " + e.getMessage(), 14, false));
                    taxesView.setText("Taxas: indisponível");
                });
            }
        });
    }

    private void showTrips(JSONObject o, String cabinWord) {
        flightsBox.removeAllViews();
        JSONArray data = o.optJSONArray("data");
        int shown = 0;
        JSONObject cheapest = null;
        if (data != null) for (int i = 0; i < data.length(); i++) {
            JSONObject t = data.optJSONObject(i);
            if (t == null) continue;
            if (!cabinWord.equalsIgnoreCase(t.optString("Cabin", cabinWord))) continue;
            if (cheapest == null || SeatsAeroClient.parseLong(t.opt("MileageCost")) < SeatsAeroClient.parseLong(cheapest.opt("MileageCost"))) cheapest = t;
            if (shown++ >= 15) continue;
            flightsBox.addView(tripView(t));
            flightsBox.addView(Ui.divider(this));
        }
        if (shown == 0) flightsBox.addView(Ui.text(this, "Sem detalhes de voos para esta cabine.", 14, false));

        if (cheapest != null) {
            double taxes = SeatsAeroClient.parseLong(cheapest.opt("TotalTaxes")) / 100.0;
            String tc = cheapest.optString("TaxesCurrency", "");
            String txt = Money.amount(taxes, tc.isEmpty() ? "USD" : tc);
            double taxesBase = catalog.toBase(taxes, tc.isEmpty() ? "USD" : tc);
            taxesView.setText("Taxas (opção mais barata): ≈ " + txt);
            updateTotal(taxesBase, "≈ " + txt);
        } else {
            taxesView.setText("Taxas: indisponível");
        }

        JSONArray links = o.optJSONArray("booking_links");
        if (links != null) for (int i = 0; i < links.length(); i++) {
            JSONObject l = links.optJSONObject(i);
            if (l == null || l.optString("link").isEmpty()) continue;
            MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setText("Reservar: " + l.optString("label", "site do programa"));
            String url = l.optString("link");
            b.setOnClickListener(v -> openUrl(url));
            flightsBox.addView(b);
        }
    }

    private TextView tripView(JSONObject t) {
        StringBuilder sb = new StringBuilder();
        sb.append(t.optString("FlightNumbers", "")).append("  ");
        sb.append(time(t.optString("DepartsAt"))).append(" → ").append(time(t.optString("ArrivesAt")));
        int stops = t.optInt("Stops", 0);
        sb.append("\n").append(stops == 0 ? "Direto" : stops + (stops == 1 ? " parada" : " paradas"));
        int dur = t.optInt("TotalDuration", 0);
        if (dur > 0) sb.append(" · ").append(dur / 60).append("h").append(String.format(Locale.ROOT, "%02d", dur % 60));
        long m = SeatsAeroClient.parseLong(t.opt("MileageCost"));
        if (m > 0) sb.append(" · ").append(PointsCalculator.fmt(m)).append(" milhas");
        JSONArray segs = t.optJSONArray("AvailabilitySegments");
        if (segs != null && segs.length() > 1) {
            sb.append("\n");
            for (int i = 0; i < segs.length(); i++) {
                JSONObject s = segs.optJSONObject(i);
                if (s == null) continue;
                if (i > 0) sb.append(" · ");
                sb.append(s.optString("OriginAirport")).append("→").append(s.optString("DestinationAirport"))
                        .append(" ").append(s.optString("FlightNumber"));
            }
        }
        return Ui.text(this, sb.toString(), 14, false);
    }

    /** "2026-12-10T08:35:00Z" → "10/12 08:35" (horário local do aeroporto, como vem da API). */
    private static String time(String iso) {
        if (iso == null || iso.length() < 16) return iso == null ? "" : iso;
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + " " + iso.substring(11, 16);
    }

    private void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
