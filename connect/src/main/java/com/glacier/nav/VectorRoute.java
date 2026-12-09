package com.glacier.nav;

import java.util.*;

/** Pure Java geographic window and animation math. Coordinates are lon,lat in degrees. */
final class VectorRoute {
    static final int MAX_POINTS=100;
    static final long ANIMATION_MS=900;
    static double clamp(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
    static double normalizeLon(double x){return RouteMath.lonDelta(x);}
    static double lerpLon(double a,double b,double t){return normalizeLon(a+RouteMath.lonDelta(b-a)*clamp(t,0,1));}
    static double lerpBearing(double a,double b,double t){return (a+RouteMath.lonDelta(b-a)*clamp(t,0,1)+360)%360;}
    static double fraction(long elapsed){return clamp(elapsed/(double)ANIMATION_MS,0,1);}
    static double[] point(double[][] p,double[] cum,double at){
        at=clamp(at,0,cum[cum.length-1]);int i=Arrays.binarySearch(cum,at);
        if(i>=0)return p[i].clone();i=-i-1;if(i<=0)return p[0].clone();if(i>=p.length)return p[p.length-1].clone();
        double t=(at-cum[i-1])/Math.max(1e-9,cum[i]-cum[i-1]);
        return new double[]{lerpLon(p[i-1][0],p[i][0],t),p[i-1][1]+t*(p[i][1]-p[i-1][1])};
    }
    /** Include true route vertices, clipped to an along-route distance window. Bound packet size. */
    static double[][] window(double[][] p,double[] cum,double along,double ahead){
        double from=clamp(along-100,0,cum[cum.length-1]),to=clamp(along+ahead,from,cum[cum.length-1]);
        List<double[]> result=new ArrayList<>();result.add(point(p,cum,from));
        int idx=Arrays.binarySearch(cum,from);idx=idx<0?-idx-1:idx+1;
        for(int i=idx;i<p.length&&cum[i]<to;i++)result.add(p[i]);result.add(point(p,cum,to));
        if(result.size()>500){List<double[]> bounded=new ArrayList<>();for(int i=0;i<500;i++)bounded.add(result.get((int)((long)i*(result.size()-1)/499)));result=bounded;}
        if(result.size()>MAX_POINTS){ // retain corners using progressive simplification of least-deviation vertices
            while(result.size()>MAX_POINTS){int remove=1;double best=Double.POSITIVE_INFINITY;
                for(int i=1;i<result.size()-1;i++){double[] a=result.get(i-1),b=result.get(i),c=result.get(i+1);double cost=RouteMath.meters(a,b)+RouteMath.meters(b,c)-RouteMath.meters(a,c);if(cost<best){best=cost;remove=i;}}
                result.remove(remove);
            }
        }
        return result.toArray(new double[0][]);
    }
    static double lookAhead(double nextMeters,int speed){return clamp(Math.max(200,Math.max(nextMeters*1.22,Math.max(0,speed)*7.0)),200,750);}
    /** East, north offset in meters from the camera. */
    static double[] offset(double lon,double lat,double originLon,double originLat){return new double[]{RouteMath.R*Math.toRadians(RouteMath.lonDelta(lon-originLon))*Math.cos(Math.toRadians(originLat)),RouteMath.R*Math.toRadians(lat-originLat)};}
    static double[] rotate(double east,double north,double bearing){double a=Math.toRadians(bearing);return new double[]{east*Math.cos(a)-north*Math.sin(a),east*Math.sin(a)+north*Math.cos(a)};}
}
