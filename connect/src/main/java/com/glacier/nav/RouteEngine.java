package com.glacier.nav;

import android.location.Location;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Independent geographic route, not a Google Maps screen mirror. */
final class RouteEngine {
    static final String DEMO_ENDPOINT="https://router.project-osrm.org";
    static final class Target {
        final double lat,lon; final String endpoint; final String id=UUID.randomUUID().toString();
        Target(double lat,double lon,String endpoint){this.lat=lat;this.lon=lon;this.endpoint=endpoint;}
    }
    static volatile Target target;
    static volatile String status="No map destination";
    static final class Step {
        final double at; final String direction,instruction;
        Step(double a,String d,String i){at=a;direction=d;instruction=i;}
    }
    static final class Route {
        final String id=UUID.randomUUID().toString(); final double[][] points; final double[] cum; final Step[] steps; final String geometry; final double seconds,distance;
        Route(double[][] p,Step[] s,String g,double t,double d){points=p;cum=RouteMath.cumulative(p);steps=s;geometry=g;seconds=t;distance=d;}
    }
    static final class Snapshot {
        final Target target;final Route route;final String direction,distance,instruction;final boolean waiting;final double remaining;final long seconds;
        Snapshot(Target t,Route r,String d,String dist,String i,boolean w,double rem,long sec){target=t;route=r;direction=d;distance=dist;instruction=i;waiting=w;remaining=rem;seconds=sec;}
    }
    final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    volatile Location fix;volatile Snapshot snapshot;volatile boolean closed;volatile boolean enabled;Target active;Route route;long lastRequest=-60000;int offCount;long lastFixProcessed=-1;double progress;boolean matched;
    RouteEngine(boolean enabled){this.enabled=enabled;executor.scheduleWithFixedDelay(()->{try{tick();}catch(Exception e){if(active!=null&&!closed)pending("Routing update failed · check primary phone");}},0,1,TimeUnit.SECONDS);}
    void location(Location l){fix=new Location(l);}
    void close(){closed=true;executor.shutdownNow();}
    static boolean fresh(Location l){return l!=null&&l.hasAccuracy()&&l.getAccuracy()<=50&&SystemClock.elapsedRealtime()-l.getElapsedRealtimeNanos()/1000000L<=6000;}
    void pending(String message){status=message;snapshot=new Snapshot(active,route,"UNKNOWN","—",message,true,-1,-1);}
    void tick(){
        if(closed)return;Target t=target;
        if(t==null||!enabled){snapshot=null;active=null;route=null;return;}
        if(active!=t){active=t;route=null;matched=false;offCount=0;lastRequest=-60000;lastFixProcessed=-1;snapshot=null;}
        Location l=fix;if(!fresh(l)){pending("Waiting for accurate GPS");return;}
        long now=SystemClock.elapsedRealtime();
        if(route==null){if(now-lastRequest<30000){pending("Waiting to retry route calculation");return;}fetch(l);if(route==null)return;}
        if(target!=active||closed)return;l=fix;if(!fresh(l)){pending("Waiting for accurate GPS");return;}
        RouteMath.Match m=RouteMath.nearest(route.points,route.cum,l.getLongitude(),l.getLatitude(),progress,matched);
        if(m.off>Math.max(65,l.getAccuracy()*2)){
            if(l.getElapsedRealtimeNanos()!=lastFixProcessed){offCount++;lastFixProcessed=l.getElapsedRealtimeNanos();}
            pending("Off route · checking reroute");
            if(offCount>=3&&now-lastRequest>=30000){route=null;matched=false;fetch(l);}return;
        }
        offCount=0;lastFixProcessed=l.getElapsedRealtimeNanos();progress=matched?Math.max(progress-15,m.along):m.along;matched=true;
        double length=route.cum[route.cum.length-1],remaining=Math.max(0,length-progress);
        double direct=RouteMath.meters(new double[]{l.getLongitude(),l.getLatitude()},new double[]{active.lon,active.lat});
        if(remaining<=22&&direct<=45){status="Destination reached";snapshot=new Snapshot(active,route,"STRAIGHT","0 m","Destination reached",false,0,0);return;}
        Step step=route.steps[route.steps.length-1];for(Step s:route.steps){if(s.at>=progress-5){step=s;break;}}
        long seconds=Math.round(route.seconds*remaining/Math.max(1,length));status="Map route active";
        snapshot=new Snapshot(active,route,step.direction,RouteMath.distance(Math.max(0,step.at-progress)),step.instruction,false,remaining,seconds);
    }
    void fetch(Location l){lastRequest=SystemClock.elapsedRealtime();pending("Calculating route…");Target t=active;
        try{Route candidate=download(t,l);if(closed||target!=t)return;route=candidate;matched=false;offCount=0;}
        catch(Exception e){if(!closed&&target==t)pending("Routing unavailable · retrying");}
    }
    static Route download(Target t,Location l)throws Exception{
        String coords=String.format(Locale.US,"%.6f,%.6f;%.6f,%.6f",l.getLongitude(),l.getLatitude(),t.lon,t.lat);
        URL u=new URL(t.endpoint+"/route/v1/driving/"+coords+"?steps=true&overview=full&geometries=geojson&alternatives=false");
        if(!u.getProtocol().equals("https"))throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","GLACIER-NAV/0.4.0 (personal prototype)");c.setRequestProperty("Accept","application/json");
        String raw;try{if(c.getResponseCode()!=200)throw new IOException("Routing HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Route too large");out.write(b,0,n);}raw=out.toString(StandardCharsets.UTF_8.name());}}finally{c.disconnect();}
        JSONObject root=new JSONObject(raw);if(!"Ok".equals(root.optString("code")))throw new IOException("No route");JSONObject r=root.getJSONArray("routes").getJSONObject(0);JSONArray a=r.getJSONObject("geometry").getJSONArray("coordinates");
        if(a.length()<2||a.length()>20000)throw new IOException("Route outside prototype size limit");
        double[][] p=new double[a.length()][2];JSONArray compact=new JSONArray();for(int i=0;i<a.length();i++){JSONArray point=a.getJSONArray(i);p[i][0]=point.getDouble(0);p[i][1]=point.getDouble(1);if(!Double.isFinite(p[i][0])||!Double.isFinite(p[i][1])||Math.abs(p[i][0])>180||Math.abs(p[i][1])>90)throw new IOException("Invalid coordinates");compact.put(new JSONArray().put(Math.round(p[i][0]*1e6)/1e6d).put(Math.round(p[i][1]*1e6)/1e6d));}
        double[] cum=RouteMath.cumulative(p);double length=cum[cum.length-1];double dist=r.getDouble("distance"),seconds=r.getDouble("duration");if(length<1||!Double.isFinite(dist)||dist<=0||!Double.isFinite(seconds)||seconds<0)throw new IOException("Invalid route");
        List<Step> steps=new ArrayList<>();double at=0;JSONArray legs=r.getJSONArray("legs");for(int k=0;k<legs.length();k++){JSONArray ss=legs.getJSONObject(k).getJSONArray("steps");for(int i=0;i<ss.length();i++){JSONObject st=ss.getJSONObject(i),m=st.getJSONObject("maneuver");String type=m.optString("type"),mod=m.optString("modifier"),name=st.optString("name");if(!type.equals("depart")&&!type.equals("notification")&&!type.equals("new name")){String dir=direction(type,mod);String instruction=instruction(type,mod,name,m.optInt("exit",0));steps.add(new Step(Math.min(length,at*length/dist),dir,instruction));}at+=st.optDouble("distance",0);}}
        if(steps.isEmpty()||!steps.get(steps.size()-1).instruction.equals("Arrive at destination"))steps.add(new Step(length,"STRAIGHT","Arrive at destination"));
        String geometry=compact.toString();if(geometry.getBytes(StandardCharsets.UTF_8).length>440000)throw new IOException("Route too large for prototype link");return new Route(p,steps.toArray(new Step[0]),geometry,seconds,dist);
    }
    static String direction(String t,String m){if(t.equals("arrive"))return "STRAIGHT";if(t.contains("roundabout")||t.contains("rotary"))return "ROUND";if(m.contains("uturn"))return "UTURN";if(m.contains("left"))return "LEFT";if(m.contains("right"))return "RIGHT";if(m.equals("straight"))return "STRAIGHT";return "UNKNOWN";}
    static String instruction(String t,String m,String name,int exit){String s;if(t.equals("arrive"))return "Arrive at destination";if(t.contains("roundabout")||t.contains("rotary"))s=exit>0?"Roundabout · exit "+exit:"Roundabout";else if(m.contains("uturn"))s="Make a U-turn";else if(t.equals("fork"))s="Keep "+m;else if(t.equals("off ramp"))s="Take exit "+m;else if(m.equals("straight"))s="Continue straight";else if(m.contains("left")||m.contains("right"))s="Turn "+m;else s="Check route ahead";return name.isEmpty()?s:s+" onto "+name;}
}
