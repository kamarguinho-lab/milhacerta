package com.kamarguinho.milhacerta;

import com.kamarguinho.milhacerta.core.Catalog;

import java.util.Locale;

final class Money {
    private Money() {}

    static String symbol(String cur) {
        switch (cur == null ? "" : cur.toUpperCase()) {
            case "BRL": return "R$";
            case "EUR": return "€";
            case "USD": return "US$";
            case "GBP": return "£";
            case "CAD": return "C$";
            default: return cur;
        }
    }

    static String amount(double v, String cur) {
        if (Double.isNaN(v)) return "—";
        return symbol(cur) + " " + String.format(Locale.forLanguageTag("pt-BR"), "%,.2f", v);
    }

    /** Valor em moeda base exibido na moeda escolhida pelo usuário. */
    static String fromBase(Catalog c, double base, String displayCur) {
        if (Double.isNaN(base)) return "sem preço cadastrado";
        double v = c.fromBase(base, displayCur);
        if (Double.isNaN(v)) return amount(base, c.baseCurrency);
        return amount(v, displayCur);
    }
}
