package com.kamarguinho.milhacerta.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Calcula a forma mais barata de conseguir as milhas de uma passagem:
 * usa primeiro o saldo do próprio programa, depois os pontos que você já tem
 * nos bancos (Livelo, Esfera...) e por fim compra o que faltar pelo caminho mais barato.
 */
public final class PointsCalculator {

    private PointsCalculator() {}

    /** Um caminho para comprar milhas de um programa. */
    public static class PathOption {
        public String title;               // ex.: "Comprar Livelo → transferir para Smiles"
        public String detail;              // ex.: "R$ 30,00/milheiro, 1:1 + 80% bônus"
        public double costPerMileBase;     // custo de 1 milha na moeda base
        public Catalog.Transfer transfer;  // null = compra direta no programa
        public Catalog.BuyOption buy;
        public Catalog.Account buyFrom;
    }

    public static class Plan {
        public long milesNeeded;
        public long fromOwnBalance;
        public final List<String> steps = new ArrayList<>();
        public long missingAfterBalances;
        public PathOption bestPath;        // caminho usado para comprar o que falta
        public long pointsToBuy;           // pontos a comprar (no banco ou no programa)
        public double costBase;            // custo total da compra; NaN = não há como comprar
        public final List<PathOption> allPaths = new ArrayList<>();

        public boolean coveredByBalances() {
            return missingAfterBalances <= 0;
        }
    }

    /** Todos os caminhos de compra para um programa, do mais barato para o mais caro. */
    public static List<PathOption> paths(Catalog c, String programId, String today) {
        List<PathOption> out = new ArrayList<>();
        Catalog.Account program = c.get(programId);
        if (program != null) {
            for (Catalog.BuyOption b : program.buy) {
                double per1000 = c.toBase(b.pricePer1000, b.currency);
                if (Double.isNaN(per1000) || per1000 <= 0) continue;
                PathOption p = new PathOption();
                p.title = "Comprar direto na " + program.name;
                p.detail = b.description;
                p.costPerMileBase = per1000 / 1000.0;
                p.buy = b;
                p.buyFrom = program;
                out.add(p);
            }
        }
        for (Catalog.Transfer t : c.transfersTo(programId)) {
            Catalog.Account hub = c.get(t.from);
            double mpp = t.milesPerPoint(today);
            if (hub == null || mpp <= 0) continue;
            for (Catalog.BuyOption b : hub.buy) {
                double per1000 = c.toBase(b.pricePer1000, b.currency);
                if (Double.isNaN(per1000) || per1000 <= 0) continue;
                PathOption p = new PathOption();
                p.title = "Comprar " + hub.name + " → transferir para " + c.nameOf(programId);
                double bonus = t.activeBonusPct(today);
                p.detail = b.description + " · " + ratioText(t.ratio)
                        + (bonus > 0 ? " + " + trim(bonus) + "% bônus" : " (sem bônus ativo)");
                p.costPerMileBase = per1000 / 1000.0 / mpp;
                p.transfer = t;
                p.buy = b;
                p.buyFrom = hub;
                out.add(p);
            }
        }
        Collections.sort(out, Comparator.comparingDouble(p -> p.costPerMileBase));
        return out;
    }

    /** Monta o plano completo para conseguir {@code milesNeeded} milhas no programa. */
    public static Plan plan(Catalog c, String programId, long milesNeeded,
                            Map<String, Long> wallet, String today) {
        Plan plan = new Plan();
        plan.milesNeeded = milesNeeded;
        plan.allPaths.addAll(paths(c, programId, today));
        long rem = milesNeeded;

        long own = Math.max(0, balance(wallet, programId));
        plan.fromOwnBalance = Math.min(own, rem);
        rem -= plan.fromOwnBalance;
        if (plan.fromOwnBalance > 0) {
            plan.steps.add("Usar " + fmt(plan.fromOwnBalance) + " milhas que você já tem na " + c.nameOf(programId));
        }

        // Pontos já guardados nos bancos: usa primeiro a transferência que rende mais.
        List<Catalog.Transfer> ts = c.transfersTo(programId);
        Collections.sort(ts, (a, b) -> Double.compare(b.milesPerPoint(today), a.milesPerPoint(today)));
        for (Catalog.Transfer t : ts) {
            if (rem <= 0) break;
            long bal = balance(wallet, t.from);
            double mpp = t.milesPerPoint(today);
            if (bal <= 0 || mpp <= 0) continue;
            long pointsNeeded = (long) Math.ceil(rem / mpp);
            long use = Math.min(bal, pointsNeeded);
            long got = Math.min(rem, (long) Math.floor(use * mpp));
            if (got <= 0) continue;
            rem -= got;
            plan.steps.add("Transferir " + fmt(use) + " pontos " + c.nameOf(t.from) + " → "
                    + fmt(got) + " milhas " + c.nameOf(programId));
        }
        plan.missingAfterBalances = rem;

        if (rem <= 0) {
            plan.costBase = 0;
            return plan;
        }
        if (plan.allPaths.isEmpty()) {
            plan.costBase = Double.NaN;
            plan.steps.add("Faltam " + fmt(rem) + " milhas e não há preço de compra cadastrado para este programa");
            return plan;
        }
        PathOption best = plan.allPaths.get(0);
        plan.bestPath = best;
        long pts;
        if (best.transfer != null) {
            pts = (long) Math.ceil(rem / best.transfer.milesPerPoint(today));
        } else {
            pts = rem;
        }
        pts = roundUpTo1000(pts);
        plan.pointsToBuy = pts;
        plan.costBase = pts / 1000.0 * c.toBase(best.buy.pricePer1000, best.buy.currency);
        if (best.transfer != null) {
            plan.steps.add("Comprar " + fmt(pts) + " pontos " + best.buyFrom.name + " e transferir para a "
                    + c.nameOf(programId));
        } else {
            plan.steps.add("Comprar " + fmt(pts) + " milhas direto na " + c.nameOf(programId));
        }
        return plan;
    }

    static long balance(Map<String, Long> wallet, String id) {
        if (wallet == null) return 0;
        Long v = wallet.get(id);
        return v == null ? 0 : v;
    }

    static long roundUpTo1000(long v) {
        return ((v + 999) / 1000) * 1000;
    }

    static String ratioText(double ratio) {
        if (ratio >= 1) return "1:" + trim(ratio);
        return trim(1 / ratio) + ":1";
    }

    static String trim(double d) {
        if (d == Math.rint(d)) return String.valueOf((long) d);
        return String.format(java.util.Locale.ROOT, "%.2f", d).replaceAll("0+$", "");
    }

    public static String fmt(long v) {
        return String.format(java.util.Locale.forLanguageTag("pt-BR"), "%,d", v);
    }
}
