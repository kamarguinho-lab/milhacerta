package com.kamarguinho.milhacerta.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catálogo de programas de milhas, "bancos" de pontos (Livelo, Esfera...),
 * preços de compra e regras de transferência. Classe Java pura (sem Android)
 * para poder ser testada fora do aparelho.
 */
public class Catalog {

    /** Um programa de milhas (código igual ao "Source" do seats.aero) ou um banco de pontos. */
    public static class Account {
        public String id;
        public String name;
        public boolean isHub;            // true = banco de pontos (Livelo, Esfera...)
        public String site;
        public final List<BuyOption> buy = new ArrayList<>();

        public Account(String id, String name, boolean isHub) {
            this.id = id;
            this.name = name;
            this.isHub = isHub;
        }
    }

    /** Uma forma de comprar pontos/milhas diretamente. */
    public static class BuyOption {
        public String description;
        public double pricePer1000;      // preço de 1.000 pontos na moeda abaixo
        public String currency;          // BRL, USD, EUR...

        public BuyOption(String description, double pricePer1000, String currency) {
            this.description = description;
            this.pricePer1000 = pricePer1000;
            this.currency = currency;
        }
    }

    /** Transferência de um banco de pontos para um programa. */
    public static class Transfer {
        public String from;
        public String to;
        public double ratio;             // milhas recebidas por 1 ponto enviado (1:1 = 1.0)
        public double bonusPct;          // bônus da promoção, em % (80 = +80%)
        public String validUntil;        // AAAA-MM-DD; depois disso o bônus vale 0
        public String note;

        public Transfer(String from, String to, double ratio, double bonusPct, String validUntil, String note) {
            this.from = from;
            this.to = to;
            this.ratio = ratio;
            this.bonusPct = bonusPct;
            this.validUntil = validUntil;
            this.note = note;
        }

        /** Bônus em vigor na data (AAAA-MM-DD) informada. */
        public double activeBonusPct(String today) {
            if (validUntil == null || validUntil.isEmpty() || today == null) return bonusPct;
            return today.compareTo(validUntil) <= 0 ? bonusPct : 0;
        }

        /** Milhas que chegam no programa por 1 ponto enviado. */
        public double milesPerPoint(String today) {
            return ratio * (1 + activeBonusPct(today) / 100.0);
        }
    }

    public String updated = "";
    public String baseCurrency = "BRL";
    /** Quanto vale 1 unidade de cada moeda na moeda base (BRL = 1). */
    public final Map<String, Double> rates = new LinkedHashMap<>();
    public final Map<String, Account> accounts = new LinkedHashMap<>();
    public final List<Transfer> transfers = new ArrayList<>();

    public Account get(String id) {
        return accounts.get(id);
    }

    public String nameOf(String id) {
        Account a = accounts.get(id);
        return a != null ? a.name : id;
    }

    /** Converte um valor para a moeda base. Retorna NaN se a moeda for desconhecida. */
    public double toBase(double amount, String currency) {
        if (currency == null || currency.equalsIgnoreCase(baseCurrency)) return amount;
        Double r = rates.get(currency.toUpperCase());
        return r == null ? Double.NaN : amount * r;
    }

    /** Converte da moeda base para outra moeda. */
    public double fromBase(double amountBase, String currency) {
        if (currency == null || currency.equalsIgnoreCase(baseCurrency)) return amountBase;
        Double r = rates.get(currency.toUpperCase());
        return (r == null || r == 0) ? Double.NaN : amountBase / r;
    }

    public List<Transfer> transfersTo(String programId) {
        List<Transfer> out = new ArrayList<>();
        for (Transfer t : transfers) if (t.to.equals(programId)) out.add(t);
        return out;
    }
}
