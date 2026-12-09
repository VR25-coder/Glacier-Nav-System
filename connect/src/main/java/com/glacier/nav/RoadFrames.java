package com.glacier.nav;

import org.json.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

final class RoadFrames {
    static void attach(JSONObject frame,double[][] segments)throws JSONException{
        JSONArray a=new JSONArray();for(int i=0;i<Math.min(segments.length,RoadGeometry.MAX_SEGMENTS);i++){double[] s=segments[i];if(!RoadGeometry.valid(s))continue;
            JSONArray row=new JSONArray();for(int k=0;k<4;k++)row.put(RoadGeometry.encode(s[k]));row.put(s[4]>0?1:0);a.put(row);}
        frame.put("roads",a);
        // Leave room for status and guarantee legacy RFCOMM's 8192-byte limit.
        while(a.length()>0&&frame.toString().getBytes(StandardCharsets.UTF_8).length>Protocol.MAX-160)a.remove(a.length()-1);
    }
    static double[][] decode(JSONArray a){List<double[]> r=new ArrayList<>();if(a==null)return new double[0][];
        for(int i=0;i<Math.min(a.length(),RoadGeometry.MAX_SEGMENTS);i++){JSONArray q=a.optJSONArray(i);if(q==null||q.length()!=5)continue;double[] s=new double[5];for(int k=0;k<4;k++)s[k]=RoadGeometry.decode(q.optLong(k,Long.MAX_VALUE));s[4]=q.optInt(4)==1?1:0;if(RoadGeometry.valid(s))r.add(s);}return r.toArray(new double[0][]);
    }
    // Synthetic side roads, only ever used in a visibly marked demo.
    static final double[][] DEMO={ {78.997,21.0018,79.003,21.0018,1},{78.9985,21.0023,79.0003,21.0023,0},{79.0019,21.0023,79.004,21.0023,0},{78.998,21.004,79.004,21.004,1},{79.0005,21.005,79.004,21.005,0},{78.999,21.000,78.999,21.006,0},{79.003,21.000,79.003,21.006,0},{78.998,21.003,79.001,21.003,0} };
}
