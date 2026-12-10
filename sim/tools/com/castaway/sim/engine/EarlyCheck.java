package com.castaway.sim.engine;
/** First N days on many seeds: who is alive, who starved, how much food there was. Args: days, seeds... */
public class EarlyCheck { public static void main(String[] a){
  int days=Integer.parseInt(a[0]); int totalStarved=0, totalDead=0, n=0;
  for(int k=1;k<a.length;k++){ long seed=Long.parseLong(a[k]); Sim s=Sim.create(seed,1_800_000_000_000L);
    double meals=0; int samples=0;
    for(int d=0;d<days;d++){ s.advance(1440); meals+=s.island.totalMeals(s.elapsedMinutes); samples++; }
    int alive=0, starved=0, dead=0; for(Person p:s.people){ if(p.alive&&!p.departed) alive++; else if(!p.alive&&!p.departed){ dead++; if(p.deathCause==Types.DeathCause.STARVATION) starved++; } }
    totalStarved+=starved; totalDead+=dead; n++;
    System.out.println("seed "+seed+": alive "+alive+" dead "+dead+" starved "+starved+" avg meals in store "+String.format("%.1f",meals/samples)+" fire "+s.island.fireLit);
  }
  System.out.println("TOTAL over "+n+" islands: dead "+totalDead+" starved "+totalStarved);
}}
