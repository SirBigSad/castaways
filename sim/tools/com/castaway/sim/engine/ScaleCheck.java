package com.castaway.sim.engine;
public class ScaleCheck { public static void main(String[] a){
  long t0=1_800_000_000_000L; Sim s=Sim.create(7,t0);
  s.advanceToNow(t0+86_400_000L);
  System.out.println("after 1 real day: island day "+(s.dayNumber())+" elapsed min "+s.elapsedMinutes+" (want 14400)");
  s.advanceToNow(t0+86_400_000L+3_600_000L);
  System.out.println("after +1 real hour: elapsed "+s.elapsedMinutes+" (want 15000)");
  Sim r=Sim.fromJson(s.toJson()); r.advanceToNow(t0+2*86_400_000L);
  System.out.println("reloaded, +23h: elapsed "+r.elapsedMinutes+" (want 28800)");
}}
