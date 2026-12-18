package com.glacier.nav;
import java.util.Arrays;
public final class LivePulseTest{
 static void ok(boolean v){if(!v)throw new AssertionError("Live navigation update");}
 public static void main(String[] args)throws Exception{
   LivePulse p=new LivePulse();long before=p.version();p.signal();ok(p.version()!=before);
   p.await(before,1000); // a pre-existing update must never be lost
   long seen=p.version();Thread t=new Thread(()->p.signal());t.start();p.await(seen,1000);t.join();ok(p.version()!=seen);
   ok(LivePulse.tripSummary(Arrays.asList("Turn right","300 m")).isEmpty());
   ok(LivePulse.tripSummary(Arrays.asList("18 min · 12.4 km","300 m")).equals("18 min · 12.4 km"));
   ok(LivePulse.tripSummary(Arrays.asList("18 min remaining")).equals("18 min remaining"));
   ok(LivePulse.tripSummary(Arrays.asList("Arrive at 10:15")).isEmpty());
   System.out.println("PASS: coalesced wake-up and conservative trip summary");
 }
}
