package com.glacier.nav;
public class RouteMathTest {
 static void ok(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args){double[][] p={{79,21},{79,21.001},{79.001,21.001}};double[] cum=RouteMath.cumulative(p);ok(cum[1]>110&&cum[1]<112);ok(cum[2]>210&&cum[2]<220);RouteMath.Match a=RouteMath.nearest(p,cum,79,21.0005,0,false);ok(Math.abs(a.along-55.6)<1&&a.off<1);RouteMath.Match b=RouteMath.nearest(p,cum,79.0005,21.001,100,true);ok(b.along>160&&b.along<165&&b.off<1);RouteMath.Match c=RouteMath.nearest(p,cum,79.005,21.005,0,false);ok(c.off>400);ok(RouteMath.distance(1250).equals("1.3 km"));ok(RouteMath.distance(50).equals("50 m"));System.out.println("PASS: geographic distance, segment projection, route progress, off-route distance");}
}
