package com.glacier.nav;
import java.util.*;
/** Overlapping road boxes; coverage of the route plus nearby context, not an offline routing graph. */
final class CorridorPlan {
    static final double HALF=3500, STEP=3500, SAFE=1850;
    static final int MAX_TILES=24;
    final double[][] centers;final boolean limited;
    private CorridorPlan(double[][] c,boolean l){centers=c;limited=l;}
    static CorridorPlan build(double[][] p,double[] cum){
        double length=cum[cum.length-1];List<double[]> out=new ArrayList<>();
        for(double d=0;d<length&&out.size()<MAX_TILES;d+=STEP)out.add(VectorRoute.point(p,cum,d));
        boolean limited=length>(MAX_TILES-1)*STEP+SAFE;
        if(!limited&&out.size()<MAX_TILES){double[] end=p[p.length-1];if(out.isEmpty()||RouteMath.meters(out.get(out.size()-1),end)>1)out.add(end.clone());}
        return new CorridorPlan(out.toArray(new double[0][]),limited);
    }
    static boolean covers(OfflineRoadStore.Area a,double lon,double lat,long now,double half){if(a==null||!a.fresh(now)||!RoadGeometry.coordinate(lon,lat))return false;double[] offset=VectorRoute.offset(lon,lat,a.lon,a.lat);return Math.abs(offset[0])<=half-1500&&Math.abs(offset[1])<=half-1500;}
    static boolean coversTile(OfflineRoadStore.Area a,double[] center,long now,double half){if(a==null||!a.fresh(now))return false;double[] o=VectorRoute.offset(center[0],center[1],a.lon,a.lat);double margin=half-1500-SAFE;return Math.abs(o[0])<=margin&&Math.abs(o[1])<=margin;}
}
