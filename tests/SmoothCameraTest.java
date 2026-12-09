package com.glacier.nav;
public class SmoothCameraTest {
 static void ok(boolean b,String s){if(!b)throw new AssertionError(s);}
 public static void main(String[] args){
  double[][] p={{79,21},{79,21.00015},{79.00015,21.00015},{79.0003,21.00015}};double[] cum=RouteMath.cumulative(p);
  SmoothCamera c=new SmoothCamera();double[] a=VectorRoute.point(p,cum,8),b=VectorRoute.point(p,cum,25);
  c.update(a[0],a[1],359,300,true,p,true,1000);c.update(b[0],b[1],1,300,true,p,false,2000);
  ok(c.track!=null,"follow actual corner");double[] mid=c.position(2500);ok(RouteMath.nearest(p,cum,mid[0],mid[1],0,false).off<.1,"never cut corner");
  ok(Math.abs(c.bearing(2500))<.01,"shortest heading rotation");ok(RouteMath.meters(c.position(9000),b)<.1,"no extrapolation");
  long start=c.start;c.update(b[0],b[1],1,300,true,p,false,2600);ok(c.start==start,"duplicate frame doesn't restart animation");
  c.update(79.001,21.001,20,300,false,p,false,3000);ok(c.track==null,"off-route GPS not snapped");
  c.clear();ok(!c.initialized,"reset stale camera");
  ok(SmoothCamera.maySnap(7,12,false)&&!SmoothCamera.maySnap(21,35,false)&&!SmoothCamera.maySnap(4,12,true),"conservative snap threshold");
  ok(SmoothCamera.stableZoom(310,300)==300&&SmoothCamera.stableZoom(380,300)==380,"zoom hysteresis");
  System.out.println("PASS: path-following camera, corner, duplicate frames, stale reset, snap threshold, zoom hysteresis");
 }
}
