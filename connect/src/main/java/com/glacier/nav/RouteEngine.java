package com.glacier.nav;

import android.location.Location;
import android.content.Context;
import android.util.AtomicFile;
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
        final double lat,lon; final String endpoint; final boolean resume; final String id=UUID.randomUUID().toString();
        Target(double lat,double lon,String endpoint){this(lat,lon,endpoint,false);}
        Target(double lat,double lon,String endpoint,boolean resume){this.lat=lat;this.lon=lon;this.endpoint=endpoint;this.resume=resume;}
    }
    static volatile Target target;
    static volatile String status="No map destination";
    static volatile String archiveStatus="No journey route saved in this session";
    static final class Step {
        final double at; final String direction,instruction;
        Step(double a,String d,String i){at=a;direction=d;instruction=i;}
    }
    static final class Route {
        final String id=UUID.randomUUID().toString(); final double[][] points; final double[] cum; final Step[] steps; final double seconds,distance;
        Route(double[][] p,Step[] s,double t,double d){points=p;cum=RouteMath.cumulative(p);steps=s;seconds=t;distance=d;}
    }
    static final class Snapshot {
        final Target target;final Route route;final String direction,distance,instruction;final boolean waiting;final double remaining,along;final long seconds;
        Snapshot(Target t,Route r,String d,String dist,String i,boolean w,double rem,long sec,double along){target=t;route=r;direction=d;distance=dist;instruction=i;waiting=w;remaining=rem;seconds=sec;this.along=along;}
    }
    final AtomicFile archive; boolean restoreAttempted;
    final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    volatile java.util.function.Consumer<Route> onRoute;
    volatile Location fix;volatile Snapshot snapshot;volatile boolean closed;volatile boolean enabled;Target active;Route route;long lastRequest=-60000;int offCount;long lastFixProcessed=-1;double progress;boolean matched;
    RouteEngine(Context context,boolean enabled){archive=new AtomicFile(new File(context.getFilesDir(),"journey-route-v1.bin"));this.enabled=enabled;executor.scheduleWithFixedDelay(()->{try{tick();}catch(Exception e){if(active!=null&&!closed)pending("Routing update failed · check primary phone");}},0,1,TimeUnit.SECONDS);}
    void location(Location l){fix=new Location(l);}
    void close(){closed=true;executor.shutdownNow();}
    static boolean fresh(Location l){if(l==null||!l.hasAccuracy()||!Float.isFinite(l.getAccuracy())||l.getAccuracy()<=0||l.getAccuracy()>50||!RoadGeometry.coordinate(l.getLongitude(),l.getLatitude()))return false;long age=SystemClock.elapsedRealtime()-l.getElapsedRealtimeNanos()/1000000L;return age>=0&&age<=6000;}
    void pending(String message){status=message;Snapshot old=snapshot;snapshot=new Snapshot(active,route,"UNKNOWN","—",message,true,-1,-1,matched?progress:0);if(old==null||old.target!=active||!old.instruction.equals(message))PhoneService.navigationPulse.signal();}
    void tick(){
        if(closed)return;Target t=target;
        if(t==null||!enabled){snapshot=null;active=null;route=null;return;}
        if(active!=t){archiveStatus="Saving planned route when available";if(onRoute!=null)onRoute.accept(null);active=t;route=null;matched=false;offCount=0;lastRequest=-60000;lastFixProcessed=-1;snapshot=null;restoreAttempted=false;}
        Location l=fix;if(!fresh(l)){pending("Waiting for accurate GPS");return;}
        long now=SystemClock.elapsedRealtime();
        if(route==null&&active.resume&&!restoreAttempted){restoreAttempted=true;restore(l);}
        if(route==null){if(now-lastRequest<30000){pending("Waiting to retry route calculation");return;}fetch(l);if(route==null)return;}
        if(target!=active||closed)return;l=fix;if(!fresh(l)){pending("Waiting for accurate GPS");return;}
        RouteMath.Match m=RouteMath.nearest(route.points,route.cum,l.getLongitude(),l.getLatitude(),progress,matched);
        if(m.off>Math.max(65,l.getAccuracy()*2)){
            if(l.getElapsedRealtimeNanos()!=lastFixProcessed){offCount++;lastFixProcessed=l.getElapsedRealtimeNanos();}
            pending("Off route · checking reroute");
            if(offCount>=3&&now-lastRequest>=30000){fetch(l);}return;
        }
        offCount=0;lastFixProcessed=l.getElapsedRealtimeNanos();progress=matched?Math.max(progress-15,m.along):m.along;matched=true;
        double length=route.cum[route.cum.length-1],remaining=Math.max(0,length-progress);
        double direct=RouteMath.meters(new double[]{l.getLongitude(),l.getLatitude()},new double[]{active.lon,active.lat});
        if(remaining<=22&&direct<=45){status="Destination reached";Snapshot old=snapshot;snapshot=new Snapshot(active,route,"STRAIGHT","0 m","Destination reached",false,0,0,length);if(old==null||!old.instruction.equals("Destination reached"))PhoneService.navigationPulse.signal();return;}
        Step step=route.steps[route.steps.length-1];for(Step s:route.steps){if(s.at>=progress-5){step=s;break;}}
        long seconds=Math.round(route.seconds*remaining/Math.max(1,length));status="Map route active";
        Snapshot old=snapshot;snapshot=new Snapshot(active,route,step.direction,RouteMath.distance(Math.max(0,step.at-progress)),step.instruction,false,remaining,seconds,progress);if(old==null||old.target!=active||old.route!=route||old.waiting||!old.direction.equals(step.direction)||!old.instruction.equals(step.instruction))PhoneService.navigationPulse.signal();
    }
    void fetch(Location l){lastRequest=SystemClock.elapsedRealtime();pending("Calculating route…");Target t=active;
        try{Route candidate=download(t,l);if(closed||target!=t)return;route=candidate;matched=false;offCount=0;save(t,candidate);if(onRoute!=null)onRoute.accept(candidate);}
        catch(Exception e){if(!closed&&target==t)pending("Routing unavailable · retrying");}
    }
    void save(Target t,Route r){FileOutputStream f=null;try{double[] at=new double[r.steps.length];String[] directions=new String[at.length],instructions=new String[at.length];for(int i=0;i<at.length;i++){at[i]=r.steps[i].at;directions[i]=r.steps[i].direction;instructions[i]=r.steps[i].instruction;}JourneyArchive.Data d=new JourneyArchive.Data(t.lat,t.lon,t.endpoint,System.currentTimeMillis(),r.points,at,directions,instructions,r.seconds,r.distance);f=archive.startWrite();DataOutputStream out=new DataOutputStream(new BufferedOutputStream(f));JourneyArchive.write(out,d);out.flush();archive.finishWrite(f);f=null;archiveStatus="Journey route and directions saved";}catch(Exception e){if(f!=null)archive.failWrite(f);archiveStatus="Route archive failed · keep sharing active";}}
    void restore(Location l){Target t=active;try(DataInputStream in=new DataInputStream(new BufferedInputStream(archive.openRead()))){JourneyArchive.Data d=JourneyArchive.read(in);if(!d.matches(t.lat,t.lon,t.endpoint,System.currentTimeMillis()))return;double[] cum=RouteMath.cumulative(d.points);RouteMath.Match m=RouteMath.nearest(d.points,cum,l.getLongitude(),l.getLatitude(),0,false);if(m.off>Math.max(50,l.getAccuracy()))return;Step[] steps=new Step[d.at.length];for(int i=0;i<steps.length;i++)steps[i]=new Step(d.at[i],d.directions[i],d.instructions[i]);if(closed||target!=t)return;route=new Route(d.points,steps,d.seconds,d.distance);matched=false;offCount=0;archiveStatus="Saved journey restored";if(onRoute!=null)onRoute.accept(route);}catch(Exception ignored){}}
    static Route download(Target t,Location l)throws Exception{
        String coords=String.format(Locale.US,"%.6f,%.6f;%.6f,%.6f",l.getLongitude(),l.getLatitude(),t.lon,t.lat);
        URL u=new URL(t.endpoint+"/route/v1/driving/"+coords+"?steps=true&overview=full&geometries=geojson&alternatives=false");
        if(!u.getProtocol().equals("https"))throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","GLACIER-NAV/0.5.8 (personal prototype)");c.setRequestProperty("Accept","application/json");
        String raw;try{if(c.getResponseCode()!=200)throw new IOException("Routing HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Route too large");out.write(b,0,n);}raw=out.toString(StandardCharsets.UTF_8.name());}}finally{c.disconnect();}
        JSONObject root=new JSONObject(raw);if(!"Ok".equals(root.optString("code")))throw new IOException("No route");JSONObject r=root.getJSONArray("routes").getJSONObject(0);JSONArray a=r.getJSONObject("geometry").getJSONArray("coordinates");
        if(a.length()<2||a.length()>20000)throw new IOException("Route outside prototype size limit");
        double[][] p=new double[a.length()][2];for(int i=0;i<a.length();i++){JSONArray point=a.getJSONArray(i);p[i][0]=point.getDouble(0);p[i][1]=point.getDouble(1);if(!Double.isFinite(p[i][0])||!Double.isFinite(p[i][1])||Math.abs(p[i][0])>180||Math.abs(p[i][1])>90)throw new IOException("Invalid coordinates");}
        double[] cum=RouteMath.cumulative(p);double length=cum[cum.length-1];double dist=r.getDouble("distance"),seconds=r.getDouble("duration");if(length<1||!Double.isFinite(dist)||dist<=0||!Double.isFinite(seconds)||seconds<0)throw new IOException("Invalid route");
        List<Step> steps=new ArrayList<>();double at=0;JSONArray legs=r.getJSONArray("legs");for(int k=0;k<legs.length();k++){JSONArray ss=legs.getJSONObject(k).getJSONArray("steps");for(int i=0;i<ss.length();i++){JSONObject st=ss.getJSONObject(i),m=st.getJSONObject("maneuver");String type=m.optString("type"),mod=m.optString("modifier"),name=st.optString("name");if(!type.equals("depart")&&!type.equals("notification")&&!type.equals("new name")){String dir=direction(type,mod);String instruction=instruction(type,mod,name,m.optInt("exit",0));steps.add(new Step(Math.min(length,at*length/dist),dir,instruction));}at+=st.optDouble("distance",0);}}
        if(steps.isEmpty()||!steps.get(steps.size()-1).instruction.equals("Arrive at destination"))steps.add(new Step(length,"STRAIGHT","Arrive at destination"));
        return new Route(p,steps.toArray(new Step[0]),seconds,dist);
    }
    static String direction(String t,String m){if(t.equals("arrive"))return "STRAIGHT";if(t.contains("roundabout")||t.contains("rotary"))return "ROUND";if(m.contains("uturn"))return "UTURN";if(m.contains("left"))return m.contains("slight")||t.equals("fork")?"SLIGHT_LEFT":m.contains("sharp")?"SHARP_LEFT":"LEFT";if(m.contains("right"))return m.contains("slight")||t.equals("fork")?"SLIGHT_RIGHT":m.contains("sharp")?"SHARP_RIGHT":"RIGHT";if(m.equals("straight"))return "STRAIGHT";return "UNKNOWN";}
    static String instruction(String t,String m,String name,int exit){String s;if(t.equals("arrive"))return "Arrive at destination";if(t.contains("roundabout")||t.contains("rotary"))s=exit>0?"Roundabout · exit "+exit:"Roundabout";else if(m.contains("uturn"))s="Make a U-turn";else if(t.equals("fork"))s="Keep "+m;else if(t.equals("off ramp"))s="Take exit "+m;else if(m.equals("straight"))s="Continue straight";else if(m.contains("left")||m.contains("right"))s="Turn "+m;else s="Check route ahead";return name.isEmpty()?s:s+" onto "+name;}
}
