package com.glacier.nav;
import java.io.*;
public class OfflineRoadStoreTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static void rejects(byte[] b)throws Exception{try{OfflineRoadStore.read(new DataInputStream(new ByteArrayInputStream(b)));throw new AssertionError("accepted damaged map");}catch(IOException expected){}}
    public static void main(String[] args)throws Exception{
        long now=1700000000000L;double[][] segments={{79,21,79.001,21,1},{79.001,21,79.001,21.001,0}};
        OfflineRoadStore.Area original=new OfflineRoadStore.Area(79,21,now,segments);
        ByteArrayOutputStream buf=new ByteArrayOutputStream();OfflineRoadStore.write(new DataOutputStream(buf),original);byte[] bytes=buf.toByteArray();
        OfflineRoadStore.Area copy=OfflineRoadStore.read(new DataInputStream(new ByteArrayInputStream(bytes)));
        check(copy.segments.length==2&&copy.segments[1][3]==21.001,"round trip");check(copy.covers(79.02,21,now+1000),"inside");check(!copy.covers(79.05,21,now+1000),"outside");check(!copy.covers(79,21,now+OfflineRoadStore.MAX_AGE+1),"expired");check(!copy.fresh(now-1),"clock rollback");
        rejects(java.util.Arrays.copyOf(bytes,bytes.length-1));byte[] damaged=bytes.clone();damaged[0]=0;rejects(damaged);damaged=bytes.clone();damaged[28]=127;rejects(damaged);rejects(java.util.Arrays.copyOf(bytes,bytes.length+1));
        check(RoadGeometry.nearby(copy.segments,79,21).length==2,"cached nearby roads selected");
        System.out.println("OfflineRoadStoreTest passed");
    }
}
