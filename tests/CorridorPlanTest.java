package com.glacier.nav;
public class CorridorPlanTest {
 static void ok(boolean v,String s){if(!v)throw new AssertionError(s);}
 public static void main(String[] args){double[][] p={{79,21},{79.04,21},{79.04,21.07},{79.1,21.07}};double[] c=RouteMath.cumulative(p);CorridorPlan plan=CorridorPlan.build(p,c);ok(!plan.limited,"short route");ok(plan.centers.length>3,"multiple areas");
 for(double d=0;d<=c[c.length-1];d+=25){double[] pos=VectorRoute.point(p,c,d);boolean found=false;for(double[] center:plan.centers)if(RouteMath.meters(pos,center)<=CorridorPlan.SAFE)found=true;ok(found,"route sample uncovered");}
 double[][] longP={{79,21},{82,21}};ok(CorridorPlan.build(longP,RouteMath.cumulative(longP)).limited,"long route bounded");
 long now=1700000000000L;OfflineRoadStore.Area a=new OfflineRoadStore.Area(79,21,now,new double[][]{{79,21,79.001,21,1}});
 ok(a.covers(79.03,21.03,now),"local square corner");ok(!a.covers(79.06,21,now),"outside");ok(CorridorPlan.coversTile(a,new double[]{79.01,21},now,5000),"reuse local tile");ok(!CorridorPlan.coversTile(a,new double[]{79.03,21},now,5000),"don't claim full corridor if near edge");ok(!a.covers(79,21,now+OfflineRoadStore.MAX_AGE+1),"expired");
 System.out.println("CorridorPlanTest passed");}
}
