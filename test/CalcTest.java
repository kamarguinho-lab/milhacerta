import com.kamarguinho.milhacerta.core.*;
import java.util.*;
public class CalcTest {
  static void check(boolean b, String m){ if(!b) throw new AssertionError(m); System.out.println("ok: "+m); }
  public static void main(String[] a){
    Catalog c = new Catalog();
    c.rates.put("USD", 5.0);
    Catalog.Account sm = new Catalog.Account("smiles","Smiles",false);
    sm.buy.add(new Catalog.BuyOption("direto", 70, "BRL"));
    Catalog.Account lv = new Catalog.Account("livelo","Livelo",true);
    lv.buy.add(new Catalog.BuyOption("promo", 30, "BRL"));
    Catalog.Account lm = new Catalog.Account("lifemiles","LifeMiles",false);
    lm.buy.add(new Catalog.BuyOption("promo", 15, "USD"));
    c.accounts.put("smiles",sm); c.accounts.put("livelo",lv); c.accounts.put("lifemiles",lm);
    c.transfers.add(new Catalog.Transfer("livelo","smiles",1.0,80,"2026-12-01",""));
    // paths: livelo w/ bonus = 30/1000/1.8 = 0.01667 < 0.07
    List<PointsCalculator.PathOption> p = PointsCalculator.paths(c,"smiles","2026-11-27");
    check(p.size()==2 && p.get(0).transfer!=null, "transfer is cheapest");
    check(Math.abs(p.get(0).costPerMileBase - 30.0/1000/1.8) < 1e-9, "cpm with bonus");
    // expired bonus
    p = PointsCalculator.paths(c,"smiles","2026-12-02");
    check(Math.abs(p.get(0).costPerMileBase - 0.03) < 1e-9, "bonus expires");
    // plan with wallet
    Map<String,Long> w = new HashMap<>(); w.put("smiles",10000L); w.put("livelo",5000L);
    PointsCalculator.Plan pl = PointsCalculator.plan(c,"smiles",50000,w,"2026-11-27");
    // own 10000, livelo 5000*1.8=9000 -> rem 31000 -> buy ceil(31000/1.8)=17223 -> 18000 pts -> R$540
    check(pl.fromOwnBalance==10000, "own");
    check(pl.missingAfterBalances==31000, "after hubs "+pl.missingAfterBalances);
    check(pl.pointsToBuy==18000, "to buy "+pl.pointsToBuy);
    check(Math.abs(pl.costBase-540)<1e-9, "cost "+pl.costBase);
    // currency conversion
    pl = PointsCalculator.plan(c,"lifemiles",30000,null,"2026-11-27");
    check(Math.abs(pl.costBase-30*15*5.0)<1e-9, "usd cost "+pl.costBase);
    // covered
    w.put("smiles",60000L);
    pl = PointsCalculator.plan(c,"smiles",50000,w,"2026-11-27");
    check(pl.costBase==0 && pl.coveredByBalances(), "covered");
    // no path
    pl = PointsCalculator.plan(c,"united",10000,null,"2026-11-27");
    check(Double.isNaN(pl.costBase), "no path NaN");
    pl.steps.forEach(System.out::println);
  }
}
