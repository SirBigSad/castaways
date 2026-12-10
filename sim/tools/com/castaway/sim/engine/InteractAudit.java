package com.castaway.sim.engine;
import java.util.*;
/** Samples every 10 minutes: what people do in storms, at night, alone far away, and with hurt hands or legs. */
public class InteractAudit { public static void main(String[] a){
  Sim s=Sim.create(Long.parseLong(a[0]),1_800_000_000_000L); int days=Integer.parseInt(a[1]);
  Map<String,Integer> storm=new TreeMap<>(), night=new TreeMap<>(), hand=new TreeMap<>(), heavyRain=new TreeMap<>();
  int farAlone=0, farWith=0, stormN=0, nightN=0, handN=0, rainN=0, sickWorking=0, sickN=0, total=0;
  for(int i=0;i<days*144;i++){ s.advance(10);
    int[] at=new int[Types.Place.values().length];
    for(Person p:s.people) if(p.alive&&!p.departed) at[p.location.ordinal()]++;
    for(Person p:s.people){ if(!p.alive||p.departed||p.ageYears<13) continue; total++;
      String act=p.activity.name();
      boolean outdoorWork = p.activity==Types.Activity.FORAGE||p.activity==Types.Activity.FISH||p.activity==Types.Activity.EXPLORE||p.activity==Types.Activity.HUNT||p.activity==Types.Activity.COLLECT_FIREWOOD||p.activity==Types.Activity.COLLECT_WATER||p.activity==Types.Activity.SWIM||p.activity==Types.Activity.CLIMB||p.activity==Types.Activity.GATHER_HERBS;
      if(s.island.storm){ stormN++; storm.merge(outdoorWork?"OUTDOOR:"+act:act,1,Integer::sum);} 
      else if(s.island.rainMmPerHour>6){ rainN++; heavyRain.merge(outdoorWork?"OUTDOOR:"+act:act,1,Integer::sum);} 
      int h=s.hourOfDay(); if(h>=22||h<5){ nightN++; night.merge(act,1,Integer::sum);} 
      if(Geography.walkMinutes(Types.Place.BEACH,p.location)>60){ if(at[p.location.ordinal()]<=1) farAlone++; else farWith++; }
      boolean hurtHand=false, sick=false;
      for(BodyCondition c:p.body.conditions){ if(c.part!=null && c.part.name().startsWith("HAND") && c.severity>=25 && !WoundCare.isInsectBite(c)) hurtHand=true; if((c.type==Types.ConditionType.FEVER||c.type==Types.ConditionType.ILLNESS||c.type==Types.ConditionType.FOOD_POISONING)&&c.severity>=30) sick=true; }
      if(hurtHand){ handN++; hand.merge(act,1,Integer::sum);} 
      if(sick){ sickN++; if(outdoorWork||p.activity==Types.Activity.BUILD_SHELTER||p.activity==Types.Activity.MAKE_TOOL) sickWorking++; }
    } }
  System.out.println("far from camp: alone "+farAlone+" with someone "+farWith);
  System.out.println("sick (sev>=30) samples "+sickN+" of which hard work "+sickWorking);
  print("STORM",storm,stormN); print("HEAVY RAIN",heavyRain,rainN); print("DEEP NIGHT",night,nightN); print("HURT HAND",hand,handN);
 }
 static void print(String t, Map<String,Integer> m, int n){ System.out.println("== "+t+" ("+n+" samples)"); m.entrySet().stream().sorted((x,y)->y.getValue()-x.getValue()).limit(9).forEach(e->System.out.printf("  %4.1f%% %s%n",100.0*e.getValue()/Math.max(1,n),e.getKey())); }
}
