package com.glacier.nav;

/** Pure Java route geometry helpers, coordinates in [longitude, latitude]. */
final class RouteMath {
    static final double R=6371000;
    static double lonDelta(double d){return ((d+540)%360)-180;}
    static double meters(double[] a,double[] b){
        double x=Math.toRadians(lonDelta(b[0]-a[0]))*Math.cos(Math.toRadians((a[1]+b[1])/2));
        double y=Math.toRadians(b[1]-a[1]);return R*Math.hypot(x,y);
    }
    static double[] cumulative(double[][] p){double[] c=new double[p.length];for(int i=1;i<p.length;i++)c[i]=c[i-1]+meters(p[i-1],p[i]);return c;}
    static final class Match { final double along,off;Match(double a,double o){along=a;off=o;} }
    static Match nearest(double[][] p,double[] cum,double lon,double lat,double previous,boolean initialized){
        double cos=Math.cos(Math.toRadians(lat)), best=Double.POSITIVE_INFINITY, off=best, along=0;
        for(int i=1;i<p.length;i++){
            double ax=R*Math.toRadians(lonDelta(p[i-1][0]-lon))*cos,ay=R*Math.toRadians(p[i-1][1]-lat);
            double bx=R*Math.toRadians(lonDelta(p[i][0]-lon))*cos,by=R*Math.toRadians(p[i][1]-lat);
            double dx=bx-ax,dy=by-ay,den=dx*dx+dy*dy;
            double t=den==0?0:Math.max(0,Math.min(1,-(ax*dx+ay*dy)/den));
            double d=Math.hypot(ax+t*dx,ay+t*dy),s=cum[i-1]+t*(cum[i]-cum[i-1]);
            // Prefer continuity near intersections, without preventing a later recovery.
            double score=d+(initialized?Math.min(100,Math.max(0,Math.abs(s-previous)-80)*.06):0);
            if(score<best){best=score;off=d;along=s;}
        }return new Match(along,off);
    }
    static String distance(double m){return m>=1000?String.format(java.util.Locale.US,"%.1f km",m/1000):Math.round(Math.max(0,m)/10)*10+" m";}
}
