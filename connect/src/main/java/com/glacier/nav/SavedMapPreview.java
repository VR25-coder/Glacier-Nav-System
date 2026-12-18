package com.glacier.nav;

/** Static viewport for downloaded roads only; never a live position or routing fix. */
final class SavedMapPreview {
    final double lon,lat;
    final double[][] roads;
    private SavedMapPreview(double lon,double lat,double[][] roads){this.lon=lon;this.lat=lat;this.roads=roads;}
    static SavedMapPreview create(OfflineRoadStore.Area area,long now){
        if(area==null||!area.fresh(now)||!RoadGeometry.coordinate(area.lon,area.lat))return null;
        double lon=area.lon,lat=area.lat;
        double[][] roads=RoadGeometry.nearby(area.segments,lon,lat);
        if(roads.length==0){
            // Rural cache: use the nearest valid segment endpoint as a viewport, not GPS.
            double best=Double.POSITIVE_INFINITY;double[] chosen=null;
            for(double[] s:area.segments)if(RoadGeometry.valid(s)){
                double d=RoadGeometry.distance(s,lon,lat);if(d<best){best=d;chosen=s;}
            }
            if(chosen==null)return null;
            lon=chosen[0];lat=chosen[1];roads=RoadGeometry.nearby(area.segments,lon,lat);
        }
        return roads.length==0?null:new SavedMapPreview(lon,lat,roads);
    }
    static boolean validViewport(boolean preview,boolean live,double lon,double lat,int roads){
        return preview&&!live&&roads>0&&RoadGeometry.coordinate(lon,lat);
    }
}
