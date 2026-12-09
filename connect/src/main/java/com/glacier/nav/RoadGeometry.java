package com.glacier.nav;

import java.util.*;

/** Actual geographic road segments. Each row is lon1,lat1,lon2,lat2,majorFlag. */
final class RoadGeometry {
    static final int MAX_SEGMENTS=100;
    static boolean coordinate(double lon,double lat){return Double.isFinite(lon)&&Double.isFinite(lat)&&Math.abs(lon)<=180&&Math.abs(lat)<=85;}
    static boolean valid(double[] s){return s!=null&&s.length==5&&coordinate(s[0],s[1])&&coordinate(s[2],s[3])&&RouteMath.meters(new double[]{s[0],s[1]},new double[]{s[2],s[3]})>=.5;}
    static double distance(double[] s,double lon,double lat){
        double[] a=VectorRoute.offset(s[0],s[1],lon,lat), b=VectorRoute.offset(s[2],s[3],lon,lat);
        double dx=b[0]-a[0],dy=b[1]-a[1],den=dx*dx+dy*dy;
        double t=den>0?VectorRoute.clamp(-(a[0]*dx+a[1]*dy)/den,0,1):0;
        return Math.hypot(a[0]+t*dx,a[1]+t*dy);
    }
    static double[][] nearby(double[][] segments,double lon,double lat){
        if(!coordinate(lon,lat))return new double[0][];
        final class Ranked {final double[] segment;final double score;Ranked(double[] s,double score){segment=s;this.score=score;}}
        List<Ranked> found=new ArrayList<>();for(double[] s:segments)if(valid(s)){double d=distance(s,lon,lat);if(d<=1500)found.add(new Ranked(s,d*(s[4]>0?.75:1)));}
        // Nearby junctions first, with a small preference for arterial roads.
        found.sort(Comparator.comparingDouble(r->r.score));
        double[][] out=new double[Math.min(found.size(),MAX_SEGMENTS)][];for(int i=0;i<out.length;i++)out[i]=found.get(i).segment;return out;
    }
    static long encode(double v){return Math.round(v*1e6);}
    static double decode(long v){return v/1e6d;}
}
