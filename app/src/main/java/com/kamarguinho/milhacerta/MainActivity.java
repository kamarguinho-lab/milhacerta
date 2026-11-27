package com.kamarguinho.milhacerta;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kamarguinho.milhacerta.core.Catalog;
import com.kamarguinho.milhacerta.core.PointsCalculator;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    static final String[] CABIN_LABELS = {"Executiva", "Econômica", "Premium Economy", "Primeira", "Todas as cabines"};
    static final String[] CABIN_CODES = {"J", "Y", "W", "F", "YWJF"};
    static final SimpleDateFormat ISO = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private Prefs prefs;
    private Catalog catalog;
    private EditText origin, destination, cash;
    private double cashBase = Double.NaN;
    private Button startBtn, endBtn;
    private Spinner cabin;
    private CheckBox direct;
    private TextView status;
    private ProgressBar progress;
    private final List<SeatsAeroClient.Result> results = new ArrayList<>();
    private ResultAdapter adapter;
    private String start, end;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        prefs = new Prefs(this);

        origin = findViewById(R.id.origin);
        destination = findViewById(R.id.destination);
        cash = findViewById(R.id.cash);
        startBtn = findViewById(R.id.startDate);
        endBtn = findViewById(R.id.endDate);
        cabin = findViewById(R.id.cabin);
        direct = findViewById(R.id.direct);
        status = findViewById(R.id.status);
        progress = findViewById(R.id.progress);

        cabin.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, CABIN_LABELS));

        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, 30);
        String defStart = ISO.format(c.getTime());
        c.add(Calendar.DAY_OF_YEAR, 30);
        String defEnd = ISO.format(c.getTime());
        start = prefs.last("start", defStart);
        end = prefs.last("end", defEnd);
        if (start.compareTo(ISO.format(new Date())) < 0) { start = defStart; end = defEnd; }
        origin.setText(prefs.last("origin", ""));
        destination.setText(prefs.last("destination", ""));
        cabin.setSelection(Integer.parseInt(prefs.last("cabin", "0")));
        direct.setChecked("1".equals(prefs.last("direct", "0")));
        cash.setText(prefs.last("cash", ""));
        ((com.google.android.material.textfield.TextInputLayout) findViewById(R.id.cashLayout))
                .setHint("Preço em dinheiro por pessoa em " + prefs.currency() + " (opcional)");
        updateDateButtons();

        startBtn.setOnClickListener(v -> pickDate(true));
        endBtn.setOnClickListener(v -> pickDate(false));
        findViewById(R.id.swap).setOnClickListener(v -> {
            String o = origin.getText().toString();
            origin.setText(destination.getText());
            destination.setText(o);
        });
        findViewById(R.id.search).setOnClickListener(v -> search());

        RecyclerView rv = findViewById(R.id.results);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ResultAdapter();
        rv.setAdapter(adapter);

        // Atualiza o catálogo de preços em segundo plano (silencioso)
        io.execute(() -> {
            try { CatalogStore.refresh(this); } catch (Exception ignored) { }
            main.post(this::reloadCatalog);
        });

        if (prefs.apiKey().isEmpty()) showKeyHelp();
    }

    @Override
    protected void onResume() {
        super.onResume();
        reloadCatalog();
    }

    private void reloadCatalog() {
        catalog = CatalogStore.load(this);
        recomputeCosts();
    }

    private void updateDateButtons() {
        startBtn.setText("De " + br(start));
        endBtn.setText("Até " + br(end));
    }

    static String br(String iso) {
        if (iso == null || iso.length() < 10) return iso;
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    private void pickDate(boolean isStart) {
        String cur = isStart ? start : end;
        Calendar c = Calendar.getInstance();
        try { c.setTime(ISO.parse(cur)); } catch (Exception ignored) { }
        DatePickerDialog d = new DatePickerDialog(this, (view, y, m, day) -> {
            Calendar s = Calendar.getInstance();
            s.set(y, m, day);
            String v = ISO.format(s.getTime());
            if (isStart) {
                start = v;
                if (end.compareTo(start) < 0) end = start;
            } else {
                end = v.compareTo(start) < 0 ? start : v;
            }
            updateDateButtons();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
        d.show();
    }

    private void search() {
        String o = clean(origin.getText().toString());
        String d = clean(destination.getText().toString());
        if (o.isEmpty() || d.isEmpty()) {
            status.setText("Informe origem e destino (códigos IATA, ex.: GRU ou DUB,ORK).");
            return;
        }
        String key = prefs.apiKey();
        if (key.isEmpty()) { showKeyHelp(); return; }

        int ci = cabin.getSelectedItemPosition();
        prefs.setLast("origin", o);
        prefs.setLast("destination", d);
        prefs.setLast("start", start);
        prefs.setLast("end", end);
        prefs.setLast("cabin", String.valueOf(ci));
        prefs.setLast("direct", direct.isChecked() ? "1" : "0");
        prefs.setLast("cash", cash.getText().toString().trim());
        hideKeyboard();

        String cabins = CABIN_CODES[ci];
        boolean onlyDirect = direct.isChecked();
        progress.setVisibility(View.VISIBLE);
        status.setText("Buscando " + o + " → " + d + "…");
        io.execute(() -> {
            try {
                List<SeatsAeroClient.Result> r = new SeatsAeroClient(key).search(o, d, start, end, cabins, onlyDirect);
                main.post(() -> {
                    progress.setVisibility(View.GONE);
                    results.clear();
                    results.addAll(r);
                    recomputeCosts();
                    status.setText(r.isEmpty()
                            ? "Nenhuma disponibilidade encontrada. O seats.aero só guarda em cache as rotas que acompanha (principalmente voos diretos). Tente aeroportos vizinhos ou outras datas."
                            : r.size() + " opções · ordenadas pelo custo estimado para conseguir as milhas");
                });
            } catch (Http.HttpException e) {
                main.post(() -> {
                    progress.setVisibility(View.GONE);
                    status.setText(e.code == 401 || e.code == 403
                            ? "Chave da API recusada. Confira em Configurações (precisa de conta Pro do seats.aero)."
                            : e.code == 429 ? "Limite diário de buscas da API atingido. Tente amanhã." : "Erro: " + e.getMessage());
                });
            } catch (Exception e) {
                main.post(() -> {
                    progress.setVisibility(View.GONE);
                    status.setText("Erro na busca: " + e.getMessage());
                });
            }
        });
    }

    /** Calcula o custo de cada opção e reordena a lista. */
    private void recomputeCosts() {
        if (catalog == null || adapter == null) return;
        cashBase = parseCash(prefs.last("cash", ""));
        Map<String, Long> wallet = prefs.wallet(catalog);
        String today = ISO.format(new Date());
        for (SeatsAeroClient.Result r : results) {
            r.costBase = PointsCalculator.plan(catalog, r.source, r.miles, wallet, today).costBase;
        }
        Collections.sort(results, (a, b) -> {
            boolean an = Double.isNaN(a.costBase), bn = Double.isNaN(b.costBase);
            if (an != bn) return an ? 1 : -1;
            if (!an && a.costBase != b.costBase) return Double.compare(a.costBase, b.costBase);
            return Long.compare(a.miles, b.miles);
        });
        adapter.notifyDataSetChanged();
    }

    /** Preço do Google Flights já buscado para este resultado (cache), na moeda base. */
    private double cachedCash(SeatsAeroClient.Result r) {
        String json = prefs.cashCache(CashPriceClient.cacheKey(r.origin, r.destination, r.date, r.cabin, prefs.currency()));
        if (json == null) return Double.NaN;
        try {
            CashPriceClient.Quote q = CashPriceClient.parse(new org.json.JSONObject(json), prefs.currency());
            return Double.isNaN(q.price) ? Double.NaN : catalog.toBase(q.price, q.currency);
        } catch (Exception e) { return Double.NaN; }
    }

    /** Preço em dinheiro digitado (na moeda escolhida) convertido para a moeda base. */
    private double parseCash(String s) {
        try {
            double v = Double.parseDouble(s.trim().replace(',', '.'));
            return v > 0 ? catalog.toBase(v, prefs.currency()) : Double.NaN;
        } catch (Exception e) { return Double.NaN; }
    }

    private static String clean(String s) {
        return s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z,]", "").replaceAll(",+", ",").replaceAll("^,|,$", "");
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        View v = getCurrentFocus();
        if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void showKeyHelp() {
        new AlertDialog.Builder(this)
                .setTitle("Falta a chave do seats.aero")
                .setMessage("As buscas usam a API do seats.aero, que exige uma assinatura Pro (uso pessoal, até 1.000 buscas por dia).\n\n"
                        + "Gere sua chave em seats.aero → Settings → API e cole em Configurações.")
                .setPositiveButton("Abrir Configurações", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                .setNegativeButton("Depois", null)
                .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_wallet) startActivity(new Intent(this, WalletActivity.class));
        else if (id == R.id.menu_prices) startActivity(new Intent(this, PricesActivity.class));
        else if (id == R.id.menu_settings) startActivity(new Intent(this, SettingsActivity.class));
        else return super.onOptionsItemSelected(item);
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    class ResultAdapter extends RecyclerView.Adapter<ResultAdapter.VH> {
        class VH extends RecyclerView.ViewHolder {
            final TextView route, date, program, miles, cost, extra;
            VH(View v) {
                super(v);
                route = v.findViewById(R.id.route);
                date = v.findViewById(R.id.date);
                program = v.findViewById(R.id.program);
                miles = v.findViewById(R.id.miles);
                cost = v.findViewById(R.id.cost);
                extra = v.findViewById(R.id.extra);
            }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_result, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            SeatsAeroClient.Result r = results.get(pos);
            h.route.setText(r.origin + " → " + r.destination);
            h.date.setText(br(r.date));
            h.program.setText(catalog.nameOf(r.source) + " · " + SeatsAeroClient.cabinName(r.cabin));
            h.miles.setText(PointsCalculator.fmt(r.miles) + " milhas");
            if (Double.isNaN(r.costBase)) {
                h.cost.setText("Sem preço de compra cadastrado para este programa");
            } else if (r.costBase == 0) {
                h.cost.setText("Você já tem pontos suficientes ✔");
            } else {
                h.cost.setText("Custo estimado p/ comprar: " + Money.fromBase(catalog, r.costBase, prefs.currency()));
            }
            double cb = cachedCash(r);
            String src = Double.isNaN(cb) ? "" : " (Google Flights)";
            if (Double.isNaN(cb)) cb = cashBase;
            if (!Double.isNaN(cb) && !Double.isNaN(r.costBase)) {
                double save = cb - r.costBase;
                int pct = (int) Math.round(save / cb * 100);
                if (save > 0) {
                    h.cost.append("\n" + (pct >= 50 ? "🔥 Oportunidade: " : "Economia: ")
                            + Money.fromBase(catalog, save, prefs.currency()) + " (" + pct + "%) vs. dinheiro" + src + ", antes das taxas");
                } else {
                    h.cost.append("\nSai mais caro que pagar em dinheiro");
                }
            }
            StringBuilder ex = new StringBuilder();
            ex.append(r.direct ? "Direto" : "Com conexão");
            if (!r.airlines.isEmpty()) ex.append(" · ").append(r.airlines);
            if (r.seats > 0) ex.append(" · ").append(r.seats).append(r.seats == 1 ? " assento" : " assentos");
            h.extra.setText(ex);
            h.itemView.setOnClickListener(v -> {
                Intent i = new Intent(MainActivity.this, DetailActivity.class);
                i.putExtra("id", r.availabilityId);
                i.putExtra("source", r.source);
                i.putExtra("miles", r.miles);
                i.putExtra("cabin", String.valueOf(r.cabin));
                i.putExtra("route", r.origin + " → " + r.destination);
                i.putExtra("date", r.date);
                i.putExtra("seats", r.seats);
                i.putExtra("cashBase", cashBase);
                i.putExtra("origin", r.origin);
                i.putExtra("destination", r.destination);
                startActivity(i);
            });
        }

        @Override
        public int getItemCount() { return results.size(); }
    }
}
