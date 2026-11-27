package com.kamarguinho.milhacerta;

import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.appcompat.app.AppCompatActivity;

import com.kamarguinho.milhacerta.core.Catalog;

import java.util.LinkedHashMap;
import java.util.Map;

/** Saldos de pontos/milhas que você já tem (fica salvo só no celular). */
public class WalletActivity extends AppCompatActivity {

    private final Map<String, EditText> fields = new LinkedHashMap<>();
    private Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        Catalog c = CatalogStore.load(this);

        ScrollView sv = new ScrollView(this);
        LinearLayout col = Ui.column(this);
        sv.addView(col);
        setContentView(sv);

        col.addView(Ui.text(this, "Informe quanto você já tem. O app usa esses saldos primeiro e só sugere comprar o que faltar.", 14, false));
        col.addView(Ui.header(this, "Bancos de pontos"));
        for (Catalog.Account a : c.accounts.values()) if (a.isHub) add(col, a);
        col.addView(Ui.header(this, "Programas de milhas"));
        for (Catalog.Account a : c.accounts.values()) if (!a.isHub) add(col, a);
    }

    private void add(LinearLayout col, Catalog.Account a) {
        col.addView(Ui.text(this, a.name, 14, true));
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setHint("0");
        long b = prefs.balance(a.id);
        if (b > 0) e.setText(String.valueOf(b));
        col.addView(e);
        fields.put(a.id, e);
    }

    @Override
    protected void onPause() {
        super.onPause();
        for (Map.Entry<String, EditText> f : fields.entrySet()) {
            String s = f.getValue().getText().toString().replaceAll("[^0-9]", "");
            long v = 0;
            try { if (!s.isEmpty()) v = Long.parseLong(s); } catch (NumberFormatException ignored) { }
            prefs.setBalance(f.getKey(), v);
        }
    }
}
