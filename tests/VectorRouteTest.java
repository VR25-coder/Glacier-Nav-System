package com.glacier.nav;
public class VectorRouteTest {
 static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 public static void main(String[] a){
  double[][] p={{79,21},{79,21.002},{79.002,21.002},{79.002,21.004}};double[] cum=RouteMath.cumulative(p);
  double[] one=VectorRoute.point(p,cum,50),two=VectorRoute.point(p,cum,100);ok(Math.abs(RouteMath.meters(one,two)-50)<.1,"along-route interpolation");
  double[][] window=VectorRoute.window(p,cum,150,250);ok(window.length>=3,"true corner retained");ok(Math.abs(RouteMath.meters(window[0],VectorRoute.point(p,cum,50)))<.1,"window begins behind rider");
  ok(Math.abs(VectorRoute.lerpBearing(359,1,.5))<.01,"heading wraps shortest way");ok(Math.abs(VectorRoute.lerpLon(179.999,-179.999,.5)+180)<.00001,"longitude wraps");
  double[] r=VectorRoute.rotate(10,0,90);ok(Math.abs(r[0])<.0001&&Math.abs(r[1]-10)<.0001,"east becomes forward when heading east");
  ok(VectorRoute.fraction(0)==0&&VectorRoute.fraction(450)==.5&&VectorRoute.fraction(1800)==1,"animation clamps, no extrapolation");
  ok(VectorRoute.lookAhead(10,0)==200&&VectorRoute.lookAhead(1000,100)==750,"bounded zoom");
  double[][] dense=new double[1000][2];for(int i=0;i<dense.length;i++){dense[i][0]=79+Math.sin(i*.02)*.00001;dense[i][1]=21+i*.000005;}double[] d=RouteMath.cumulative(dense);double[][] bounded=VectorRoute.window(dense,d,200,500);ok(bounded.length<=100&&bounded.length>=2,"bounded payload");
  System.out.println("PASS: vector window, real corners, motion interpolation, angle wrap, zoom, point budget");
 }
}
