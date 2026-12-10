package com.castaway.sim.engine;
import java.util.*;
/** Hourly sample of fire / water / food over N days for a seed. */
public class CampAudit { public static void main(String[] a){
  long seed=Long.parseLong(a[0]); int days=Integer.parseInt(a[1]);
  Sim s=Sim.create(seed,1_800_000_000_000L);
  int[] lit=new int[days/30+1], n=new int[days/30+1], nightLit=new int[days/30+1], nightN=new int[days/30+1], water0=new int[days/30+1];
  double[] water=new double[days/30+1], meals=new double[days/30+1];
  Map<String,Integer> fireLines=new TreeMap<>();
  int lastLog=0;
  for(int d=0;d<days;d++){ for(int h=0;h<24;h++){ s.advance(60);
    int m=d/30; n[m]++; if(s.island.fireLit) lit[m]++;
    if(s.isNight()){nightN[m]++; if(s.island.fireLit) nightLit[m]++;}
    double w=s.island.storedWaterLitres(s.elapsedMinutes); water[m]+=w; if(w<0.5) water0[m]++;
    meals[m]+=s.island.totalMeals(s.elapsedMinutes);
  }}
  for(EventLog.Entry e: s.log.since(0)){ if(EventLog.FIRE.equals(e.category)){ String t=e.text.replaceAll("[A-Z][a-z]+ ","X ").replaceAll("\\d+","N"); if(t.length()>70)t=t.substring(0,70); fireLines.merge(t,1,Integer::sum);} }
  int alive=0; for(Person p:s.people) if(p.alive&&!p.departed) alive++;
  System.out.println("seed "+seed+" alive "+alive);
  for(int m=0;m<lit.length&&n[m]>0;m++) System.out.printf("month %2d fireLit %3d%% nightLit %3d%% waterAvgL %5.1f waterEmpty %3d%% mealsAvg %5.1f%n",m,100*lit[m]/n[m],nightN[m]==0?0:100*nightLit[m]/nightN[m],water[m]/n[m],100*water0[m]/n[m],meals[m]/n[m]);
  fireLines.entrySet().stream().sorted((x,y)->y.getValue()-x.getValue()).limit(14).forEach(e->System.out.println(e.getValue()+"  "+e.getKey()));
}}
