package com.glacier.nav;
public class ContinuityTest {
 static void ok(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args){
  RideContinuity r=new RideContinuity();
  ok(r.navigation(1000,false,true,"RIGHT","300 m","Turn right").direction.equals("RIGHT"));
  RideContinuity.Nav n=r.navigation(2000,false,false,"NONE","","");ok(n.waiting&&n.direction.equals("RIGHT")&&n.distance.equals("—"));
  ok(r.navigation(31001,false,false,"NONE","","").direction.equals("NONE"));
  ok(r.navigation(32000,false,true,"LEFT","50 m","Turn left").direction.equals("LEFT"));
  ok(r.navigation(33000,false,true,"UNKNOWN","30 m","Road").direction.equals("UNKNOWN"));
  ok(r.navigation(34000,true,false,"NONE","","").direction.equals("NONE"));
  ok(r.navigation(35000,false,true,"NONE","","").waiting);
  ok(r.call(1000,1,"Rahul","",-1).phase.equals("RINGING"));
  RideContinuity.Call c=r.call(3000,2,"","",-1);ok(c.phase.equals("ACTIVE")&&c.start==3000&&c.name.equals("Rahul"));
  ok(r.call(7000,2,"","",-1).start==3000);ok(r.call(8000,0,"","",-1).phase.equals("IDLE"));
  ok(r.call(9000,1,"Caller","",-1).phase.equals("RINGING"));ok(r.call(10000,0,"","",-1).phase.equals("IDLE"));
  ok(r.call(11000,2,"","",-1).phase.equals("IDLE"));
  ok(r.call(12000,-1,"Caller","",-1).phase.equals("RINGING"));ok(r.call(13000,-1,"","Caller",-1).start==13000);ok(r.call(14000,-1,"","",-1).phase.equals("IDLE"));
  ok(r.call(15000,2,"","","Contact",-1).phase.equals("OUTGOING"));
  ok(r.call(16000,2,"","","Contact",-1).start==-1);
  ok(r.call(17000,2,"","Contact","",16500).start==16500);
  ok(r.call(18000,0,"","","",-1).phase.equals("IDLE"));
  System.out.println("PASS: navigation gaps, expiry, arrival, unknown maneuver, answered/rejected/ended calls, timer and fallback");
 }
}
