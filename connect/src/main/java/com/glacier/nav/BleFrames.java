package com.glacier.nav;
import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Split state so road geometry and media cannot block the live navigation queue. */
final class BleFrames {
 private static final String[][] KEYS={
   {"geometry"},{"caller","callPhase","callSeconds"},{"song","artist","playback"},
   {"roads","roadsState","savedRoads","mapPreview","previewLat","previewLon"}
 };
 static byte[] bytes(JSONObject j){return j.toString().getBytes(StandardCharsets.UTF_8);}
 static JSONObject section(JSONObject source,int channel)throws JSONException{
  JSONObject out=new JSONObject();out.put("v",1);
  if(channel==PriorityPackets.NAV){
   HashSet<String> excluded=new HashSet<>();for(String[] group:KEYS)Collections.addAll(excluded,group);
   for(Iterator<String> it=source.keys();it.hasNext();){String k=it.next();if(!excluded.contains(k))out.put(k,source.get(k));}
  }else{
   for(String key:KEYS[channel-1])if(source.has(key))out.put(key,source.get(key));
   if(channel==PriorityPackets.ROUTE)out.put("routeId",source.optString("routeId"));
  }
  return out;
 }
 static final class Merge{
  private JSONObject nav,route,call,music,roads;
  private long callReceived,navReceived;
  synchronized void reset(){nav=route=call=music=roads=null;callReceived=navReceived=0;}
  synchronized JSONObject accept(int channel,byte[] data,long now)throws JSONException{
   JSONObject j=new JSONObject(new String(data,StandardCharsets.UTF_8));if(j.optInt("v")!=1)throw new JSONException("Wrong version");
   switch(channel){
    case PriorityPackets.NAV:nav=j;navReceived=now;break;
    case PriorityPackets.ROUTE:route=j;break;
    case PriorityPackets.CALL:call=j;callReceived=now;break;
    case PriorityPackets.MUSIC:music=j;break;
    case PriorityPackets.ROADS:roads=j;break;
    default:throw new JSONException("Unknown channel");
   }
   if(nav==null)return null;
   JSONObject full=new JSONObject(nav.toString());
   if(route!=null&&nav.optString("routeId").equals(route.optString("routeId")))copy(full,route);
   if(call!=null){copy(full,call);long initial=call.optLong("callSeconds",-1);if(initial>=0)full.put("callSeconds",initial+Math.max(0,now-callReceived)/1000);}
   if(music!=null)copy(full,music);
   if(roads!=null)copy(full,roads);
   if(now-navReceived+nav.optLong("gpsAgeMs",0)>6000){full.put("gpsValid",false);full.put("speed",-1);full.put("navWaiting",true);full.put("gpsState","GPS data stale");}
   return full;
  }
  private static void copy(JSONObject to,JSONObject from)throws JSONException{for(Iterator<String> it=from.keys();it.hasNext();){String k=it.next();if(!k.equals("routeId"))to.put(k,from.get(k));}}
 }
}
