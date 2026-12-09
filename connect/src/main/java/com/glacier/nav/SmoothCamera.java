package com.glacier.nav;

/** Receiver-side camera, using only observed fixes. No forward extrapolation. */
final class SmoothCamera {
    static final long DURATION=1000;
    double[] from={0,0},to={0,0};
    double fromBearing,toBearing,fromZoom=300,toZoom=300;
    double[][] track; double[] cum; double startAlong,endAlong;
    long start; boolean initialized,matched,headingKnown;
    void clear(){initialized=false;matched=false;headingKnown=false;track=null;cum=null;}
    double fraction(long now){return VectorRoute.clamp((now-start)/(double)DURATION,0,1);}
    double[] position(long now){double t=fraction(now);if(track!=null)return VectorRoute.point(track,cum,startAlong+(endAlong-startAlong)*t);return new double[]{VectorRoute.lerpLon(from[0],to[0],t),from[1]+(to[1]-from[1])*t};}
    double bearing(long now){return VectorRoute.lerpBearing(fromBearing,toBearing,fraction(now));}
    double zoom(long now){return fromZoom+(toZoom-fromZoom)*fraction(now);}
    void update(double lon,double lat,double heading,double zoom,boolean onRoute,double[][] geometry,boolean reset,long now){
        boolean known=Double.isFinite(heading); if(!known)heading=initialized?toBearing:0;
        if(!reset&&initialized&&Math.abs(RouteMath.lonDelta(lon-to[0]))<1e-9&&Math.abs(lat-to[1])<1e-9&&Math.abs(RouteMath.lonDelta(heading-toBearing))<.01&&Math.abs(zoom-toZoom)<.1&&matched==onRoute){headingKnown=known||headingKnown;return;}
        boolean restart=reset||!initialized;
        double[] prior=restart?new double[]{lon,lat}:position(now);
        double prevBearing=restart?heading:bearing(now),prevZoom=restart?zoom:zoom(now);
        boolean oldMatched=matched;
        from=prior;to=new double[]{lon,lat};fromBearing=prevBearing;toBearing=heading;fromZoom=prevZoom;toZoom=zoom;
        track=null;cum=null;
        if(!restart&&oldMatched&&onRoute&&geometry.length>=2){
            double[] lengths=RouteMath.cumulative(geometry);
            RouteMath.Match a=RouteMath.nearest(geometry,lengths,prior[0],prior[1],0,false);
            RouteMath.Match b=RouteMath.nearest(geometry,lengths,lon,lat,a.along,true);
            double direct=RouteMath.meters(prior,to),span=b.along-a.along;
            // Avoid loops, crossovers and jumps to a parallel street.
            if(a.off<2.5&&b.off<2.5&&span>=-5&&Math.abs(span)<=Math.max(35,direct*2.5+12)&&Math.abs(span)<=110){
                track=geometry;cum=lengths;startAlong=a.along;endAlong=b.along;
            }
        }
        matched=onRoute;headingKnown=known||(!restart&&headingKnown);initialized=true;start=now;
    }
    static boolean maySnap(double off,double accuracy,boolean waiting){return !waiting&&Double.isFinite(off)&&Double.isFinite(accuracy)&&accuracy>0&&accuracy<=35&&off<=Math.min(20,Math.max(7,accuracy));}
    static double routeHeading(double[][] points,double[] lengths,double along){
        double[] a=VectorRoute.point(points,lengths,Math.max(0,along-3)),b=VectorRoute.point(points,lengths,Math.min(lengths[lengths.length-1],along+8));
        double[] d=VectorRoute.offset(b[0],b[1],a[0],a[1]);return Math.hypot(d[0],d[1])<.5?Double.NaN:(Math.toDegrees(Math.atan2(d[0],d[1]))+360)%360;
    }
    static double stableZoom(double target,double previous){return Math.abs(target-previous)<previous*.10?previous:target;}
}
