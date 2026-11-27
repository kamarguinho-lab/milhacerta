package com.kamarguinho.milhacerta;

import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.kamarguinho.milhacerta.core.Catalog;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Ajuste manual do preço do milheiro e dos bônus de transferência em vigor. */
public class PricesActivity extends AppCompatActivity {

    private static class PriceRow { String id; EditText price, cur; String origPrice, origCur; }
    private static class BonusRow { String from, to; EditText bonus, valid; String origBonus, origValid; }

    private final List<PriceRow> priceRows = new ArrayList<>();
    private final List<BonusRow> bonusRows = new ArrayList<>();
    private Prefs prefs;
    private boolean resetting;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        build();
    }

    private void build() {
        priceRows.clear();
        bonusRows.clear();
        Catalog c = CatalogStore.load(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = Ui.column(this);
        sv.addView(col);
        setContentView(sv);

        col.addView(Ui.text(this, "Os valores vêm do catálogo do app (" + MainActivity.br(c.updated) + "). "
                + "Promoções mudam toda semana: ajuste aqui quando vir uma oferta boa. Apagar um preço volta ao valor do catálogo.", 14, false));

        col.addView(Ui.header(this, "Bônus de transferência"));
        for (Catalog.Transfer t : c.transfers) {
            BonusRow r = new BonusRow();
            r.from = t.from;
            r.to = t.to;
            col.addView(Ui.text(this, c.nameOf(t.from) + " → " + c.nameOf(t.to) + "  (" + fmtNum(t.ratio) + " milha por ponto)", 14, true));
            LinearLayout row = new LinearLayout(this);
            r.bonus = field("Bônus %", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            r.valid = field("Válido até AAAA-MM-DD", InputType.TYPE_CLASS_DATETIME);
            r.origBonus = fmtNum(t.bonusPct);
            r.origValid = t.validUntil == null ? "" : t.validUntil;
            r.bonus.setText(r.origBonus);
            r.valid.setText(r.origValid);
            row.addView(r.bonus, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(r.valid, new LinearLayout.LayoutParams(0, -2, 2));
            col.addView(row);
            bonusRows.add(r);
        }

        col.addView(Ui.header(this, "Preço de compra (1.000 pontos)"));
        for (Catalog.Account a : c.accounts.values()) {
            if (!a.isHub) continue;
            addPrice(col, c, a);
        }
        for (Catalog.Account a : c.accounts.values()) {
            if (a.isHub) continue;
            addPrice(col, c, a);
        }

        col.addView(Ui.header(this, "Câmbio usado (1 unidade em " + c.baseCurrency + ")"));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : c.rates.entrySet()) sb.append(e.getKey()).append(" = ").append(fmtNum(e.getValue())).append("   ");
        col.addView(Ui.text(this, sb.toString(), 14, false));

        MaterialButton reset = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        reset.setText("Restaurar valores do catálogo");
        reset.setOnClickListener(v -> {
            prefs.clearOverrides();
            resetting = true;
            build();
            resetting = false;
            Toast.makeText(this, "Valores restaurados", Toast.LENGTH_SHORT).show();
        });
        col.addView(reset);
    }

    private void addPrice(LinearLayout col, Catalog c, Catalog.Account a) {
        PriceRow r = new PriceRow();
        r.id = a.id;
        Catalog.BuyOption b = a.buy.isEmpty() ? null : a.buy.get(0);
        col.addView(Ui.text(this, a.name + (b != null ? "  · " + b.description : ""), 14, true));
        LinearLayout row = new LinearLayout(this);
        r.price = field("Preço", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        r.cur = field("Moeda", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        r.origPrice = b == null ? "" : fmtNum(b.pricePer1000);
        r.origCur = b == null ? c.baseCurrency : b.currency;
        r.price.setText(r.origPrice);
        r.cur.setText(r.origCur);
        row.addView(r.price, new LinearLayout.LayoutParams(0, -2, 2));
        row.addView(r.cur, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(row);
        priceRows.add(r);
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setSingleLine(true);
        return e;
    }

    static String fmtNum(double d) {
        if (d == Math.rint(d)) return String.valueOf((long) d);
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private static float parse(String s) {
        try { return Float.parseFloat(s.trim().replace(',', '.')); } catch (Exception e) { return -1; }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (resetting) return;
        for (PriceRow r : priceRows) {
            String p = r.price.getText().toString().trim();
            String cur = r.cur.getText().toString().trim().toUpperCase(Locale.ROOT);
            if (p.equals(r.origPrice) && cur.equals(r.origCur)) continue;
            float v = parse(p);
            // vazio ou zero = remove o preço ajustado
            prefs.setPriceOverride(r.id, v > 0 ? v : -1, cur.isEmpty() ? "BRL" : cur);
        }
        for (BonusRow r : bonusRows) {
            String b = r.bonus.getText().toString().trim();
            String valid = r.valid.getText().toString().trim();
            if (b.equals(r.origBonus) && valid.equals(r.origValid)) continue;
            float v = b.isEmpty() ? 0 : parse(b);
            prefs.setBonusOverride(r.from, r.to, Math.max(0, v), valid.matches("\\d{4}-\\d{2}-\\d{2}") ? valid : "");
        }
    }
}
