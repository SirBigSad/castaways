package com.castaway.sim.engine;
/** Prints each person's inner numbers at a few points, to check they vary and track events. */
public class MoodAudit { public static void main(String[] a){
  Sim s=Sim.create(Long.parseLong(a[0]),1_800_000_000_000L);
  for(int d: new int[]{30,120,250,400}){ s.advance((int)(d*1440L-s.elapsedMinutes));
    System.out.println("== day "+d+" fire "+s.island.fireLit);
    for(Person p:s.people){ if(!p.alive||p.departed||p.ageYears<4) continue;
      System.out.printf("%-8s social %3.0f comfort %3.0f stress %3.0f fear %3.0f homesick %3.0f hope %3.0f morale %3.0f mood %3.0f will %3.0f%n",p.firstName,p.body.social,p.body.comfort,p.mind.stress,p.mind.fear,p.mind.homesickness,p.mind.hope,p.mind.morale,p.mind.mood,p.mind.willToLive);} }
}}
