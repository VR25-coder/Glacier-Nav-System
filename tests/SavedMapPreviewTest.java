package com.glacier.nav;
public class SavedMapPreviewTest {
    static void ok(boolean b,String message){if(!b)throw new AssertionError(message);}
    public static void main(String[] args){
        long now=1700000000000L;
        double[][] roads={{79,21,79.001,21,1}};
        OfflineRoadStore.Area area=new OfflineRoadStore.Area(79,21,now,roads);
        SavedMapPreview p=SavedMapPreview.create(area,now);
        ok(p!=null&&p.roads.length==1&&p.lon==79&&p.lat==21,"saved area visible without live fix");
        ok(SavedMapPreview.create(area,now+OfflineRoadStore.MAX_AGE+1)==null,"expired cache rejected");
        ok(SavedMapPreview.create(null,now)==null,"no cache no preview");
        OfflineRoadStore.Area rural=new OfflineRoadStore.Area(79,21,now,new double[][]{{79.032,21,79.033,21,0}});
        p=SavedMapPreview.create(rural,now);ok(p!=null&&p.lon==79.032,"sparse center uses real saved road");
        ok(SavedMapPreview.validViewport(true,false,p.lon,p.lat,p.roads.length),"preview allowed only without live fix");
        ok(!SavedMapPreview.validViewport(true,true,p.lon,p.lat,1),"live fix takes precedence");
        ok(!SavedMapPreview.validViewport(false,false,p.lon,p.lat,1),"no preview flag");
        ok(!SavedMapPreview.validViewport(true,false,Double.NaN,21,1),"invalid origin rejected");
        ok(!SavedMapPreview.validViewport(true,false,79,21,0),"empty roads rejected");
        System.out.println("PASS: no-GPS saved-map preview, sparse roads, expiration and live-fix priority");
    }
}
