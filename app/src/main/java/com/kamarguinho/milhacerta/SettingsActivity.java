package com.kamarguinho.milhacerta;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends AppCompatActivity {

    static final String REPO = "kamarguinho-lab/milhacerta";
    private static final List<String> CURRENCIES = Arrays.asList("BRL", "EUR", "USD");

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private EditText key, url, serp;
    private Spinner currency;
    private TextView info;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = Ui.column(this);
        sv.addView(col);
        setContentView(sv);

        col.addView(Ui.header(this, "Chave da API seats.aero"));
        col.addView(Ui.text(this, "Precisa de assinatura Pro do seats.aero (uso pessoal, até 1.000 buscas/dia). Gere em seats.aero → Settings → API.", 13, false));
        key = new EditText(this);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setHint("Cole sua chave aqui");
        key.setText(prefs.apiKey());
        col.addView(key);
        MaterialButton getKey = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        getKey.setText("Abrir seats.aero para pegar a chave");
        getKey.setOnClickListener(v -> open("https://seats.aero/apikey"));
        col.addView(getKey);

        col.addView(Ui.header(this, "Preço em dinheiro (SerpApi · Google Flights)"));
        col.addView(Ui.text(this, "Opcional e grátis: 250 buscas por mês. O app busca o preço em dinheiro ao abrir o detalhe de uma passagem e guarda por 12 h.", 13, false));
        serp = new EditText(this);
        serp.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        serp.setHint("Chave do SerpApi");
        serp.setText(prefs.serpKey());
        col.addView(serp);
        MaterialButton getSerp = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        getSerp.setText("Criar conta grátis no SerpApi");
        getSerp.setOnClickListener(v -> open("https://serpapi.com/users/sign_up"));
        col.addView(getSerp);

        col.addView(Ui.header(this, "Moeda para mostrar custos"));
        currency = new Spinner(this);
        currency.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, CURRENCIES));
        currency.setSelection(Math.max(0, CURRENCIES.indexOf(prefs.currency())));
        col.addView(currency);

        col.addView(Ui.header(this, "Catálogo de preços e bônus"));
        url = new EditText(this);
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(prefs.catalogUrl());
        col.addView(url);
        MaterialButton upd = new MaterialButton(this);
        upd.setText("Atualizar catálogo agora");
        upd.setOnClickListener(v -> refreshCatalog());
        col.addView(upd);

        col.addView(Ui.header(this, "Aplicativo"));
        MaterialButton app = new MaterialButton(this);
        app.setText("Atualizar app (versão " + BuildConfig.VERSION_NAME + ")");
        app.setOnClickListener(v -> checkUpdate());
        col.addView(app);

        info = Ui.text(this, "", 13, false);
        col.addView(info);
    }

    private void save() {
        prefs.setApiKey(key.getText().toString());
        prefs.setSerpKey(serp.getText().toString());
        prefs.setCurrency(CURRENCIES.get(currency.getSelectedItemPosition()));
        prefs.setCatalogUrl(url.getText().toString());
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    private void refreshCatalog() {
        save();
        info.setText("Baixando catálogo…");
        io.execute(() -> {
            try {
                String updated = CatalogStore.refresh(this);
                main.post(() -> info.setText("Catálogo atualizado (" + MainActivity.br(updated) + ")."));
            } catch (Exception e) {
                main.post(() -> info.setText("Não foi possível baixar o catálogo: " + e.getMessage()));
            }
        });
    }

    private void checkUpdate() {
        info.setText("Verificando atualização…");
        io.execute(() -> {
            try {
                JSONObject o = new JSONObject(Http.get("https://api.github.com/repos/" + REPO + "/releases/latest", null));
                String tag = o.optString("tag_name", "").replaceFirst("^v", "");
                String apk = null;
                JSONArray assets = o.optJSONArray("assets");
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.optString("name").endsWith(".apk")) apk = a.optString("browser_download_url");
                }
                String apkUrl = apk;
                main.post(() -> {
                    if (apkUrl == null || compare(tag, BuildConfig.VERSION_NAME) <= 0) {
                        info.setText("Você já está na versão mais nova (" + BuildConfig.VERSION_NAME + ").");
                        return;
                    }
                    info.setText("");
                    new AlertDialog.Builder(this)
                            .setTitle("Nova versão " + tag)
                            .setMessage("Baixar e instalar a versão " + tag + "?")
                            .setPositiveButton("Baixar", (d, w) -> open(apkUrl))
                            .setNegativeButton("Agora não", null)
                            .show();
                });
            } catch (Exception e) {
                main.post(() -> info.setText("Não foi possível verificar: " + e.getMessage()));
            }
        });
    }

    /** Compara versões "1.2.10" x "1.2.9". */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return Integer.compare(p, q);
        }
        return 0;
    }

    private static int num(String s) {
        try { return Integer.parseInt(s.replaceAll("[^0-9]", "")); } catch (Exception e) { return 0; }
    }

    private void open(String u) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception ignored) { }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
