package com.castaway.sim.engine;
/** Prints every log line between two days: seed, fromDay, toDay. */
public class LogDump { public static void main(String[] a){
  Sim s=Sim.create(Long.parseLong(a[0]),1_800_000_000_000L); int from=Integer.parseInt(a[1]), to=Integer.parseInt(a[2]);
  s.advance(to*1440);
  for(EventLog.Entry e: s.log.since((long)from*1440)) System.out.println((e.minute/1440+1)+" "+String.format("%02d:%02d",s.hourOfMinute(e.minute),s.minuteOfMinute(e.minute))+" ["+e.category+"] "+e.text);
}}
