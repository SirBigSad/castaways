package com.castaway.sim.engine;
public class FireDiag { public static void main(String[] a){
  Sim s=Sim.create(Long.parseLong(a[0]),1_800_000_000_000L); int days=Integer.parseInt(a[1]);
  int[] dieHour=new int[24]; double fuel20=0; int n20=0, lit20=0; boolean was=false; double wood=0; int outMin=0, tot=0; long relightGap=0; int relights=0; long outSince=-1;
  int[] fuelHist=new int[5]; long tend=0, coll=0; double fallen=0;
  for(int i=0;i<days*1440;i++){ s.tick(); tot++;
    boolean lit=s.island.fireLit; if(was&&!lit){dieHour[s.hourOfDay()]++; outSince=s.elapsedMinutes;} if(!was&&lit&&outSince>=0){relightGap+=s.elapsedMinutes-outSince; relights++;}
    if(!lit) outMin++; was=lit;
    for(Person q:s.people){ if(q.alive&&q.activity==Types.Activity.TEND_FIRE) tend++; if(q.alive&&q.activity==Types.Activity.COLLECT_FIREWOOD) coll++; }
    if(s.minuteOfDay()==20*60){ n20++; wood+=s.island.resource(Types.Resource.FIREWOOD); fallen+=s.forest.fallenWood; if(lit){lit20++; fuel20+=s.island.fireFuel; fuelHist[(int)Math.min(4,s.island.fireFuel/25)]++;} }
  }
  System.out.println("out share "+100*outMin/tot+"%  relights "+relights+" avg gap h "+(relights==0?0:relightGap/relights/60.0));
  System.out.println("at 20:00 lit "+lit20+"/"+n20+" avg fuel "+(lit20==0?0:fuel20/lit20)+" hist<25,50,75,100: "+java.util.Arrays.toString(fuelHist));
  System.out.println("avg woodpile at 20:00 "+wood/n20+" fallen "+fallen/n20+" tend person-min/day "+tend/(double)days+" collect person-min/day "+coll/(double)days);
  System.out.println("die by hour "+java.util.Arrays.toString(dieHour));
}}
