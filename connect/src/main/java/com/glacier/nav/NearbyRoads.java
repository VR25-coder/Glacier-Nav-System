package com.glacier.nav;

import android.location.Location;
import android.content.Context;
import android.util.AtomicFile;
import android.os.SystemClock;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Prototype-only OSM context provider. Separate worker: cannot block GPS/routing/transport. */
final class NearbyRoads {
    static final String ENDPOINT="https://overpass-api.de/api/interpreter";
    static final long MIN_REQUEST_MS=90000,MAX_AGE_MS=600000;
    static final int MAX_REQUESTS=40,MAX_RESPONSE=4*1024*1024,MAX_SEGMENTS=18000;
    static final class Cache {
        final double lon,lat; final long time; final double[][] segments;
        Cache(double lon,double lat,long time,double[][] segments){this.lon=lon;this.lat=lat;this.time=time;this.segments=segments;}
        double distance(double lon,double lat){return RouteMath.meters(new double[]{this.lon,this.lat},new double[]{lon,lat});}
    }
    final ScheduledExecutorService executor=Executors.newSingleThreadScheduledExecutor();
    volatile Location fix;volatile Cache cache;volatile boolean closed;volatile String status="Waiting for nearby roads";
    volatile HttpURLConnection connection;long lastAttempt=-MIN_REQUEST_MS,retryAfter;volatile int requests;volatile long bytes;
    final AtomicFile areaFile;
    volatile OfflineRoadStore.Area savedArea;
    volatile String offlineStatus="Checking saved area";
    volatile boolean downloading;
    long lastManual=-600000;
    NearbyRoads(Context context){areaFile=new AtomicFile(new File(context.getFilesDir(),"offline-roads-v1.bin"));executor.execute(this::loadArea);executor.scheduleWithFixedDelay(()->{try{tick();}catch(Exception e){status="Nearby roads unavailable";}},0,3,TimeUnit.SECONDS);}
    void location(Location l){fix=new Location(l);}
    void close(){closed=true;HttpURLConnection c=connection;if(c!=null)c.disconnect();executor.shutdownNow();}
    void tick(){
        if(closed||downloading)return;Location l=fix;if(!RouteEngine.fresh(l))return;
        double lon=l.getLongitude(),lat=l.getLatitude();long now=SystemClock.elapsedRealtime();
        if(!RoadGeometry.coordinate(lon,lat))return;if(savedArea!=null&&savedArea.covers(lon,lat,System.currentTimeMillis()))return;Cache old=cache;
        if(old!=null&&now-old.time<MAX_AGE_MS&&old.distance(lon,lat)<500)return;
        if(requests>=MAX_REQUESTS||bytes>=40L*1024*1024){status="Nearby road download limit reached";return;}
        if(now-lastAttempt<MIN_REQUEST_MS||now<retryAfter)return;
        lastAttempt=now;requests++;status="Updating nearby roads";
        try{double[][] roads=fetch(lon,lat,1600,MAX_RESPONSE,MAX_SEGMENTS);if(!closed){cache=new Cache(lon,lat,SystemClock.elapsedRealtime(),roads);status=roads.length>0?"Nearby roads loaded":"No nearby roads returned";}}
        catch(Exception e){retryAfter=SystemClock.elapsedRealtime()+180000;status="Nearby roads unavailable · retry later";}
    }
    double[][] fetch(double lon,double lat,double halfWidth,int maxResponse,int maxSegments)throws Exception{
        double dlat=halfWidth/111320d,dlon=dlat/Math.max(.08,Math.cos(Math.toRadians(lat)));
        if(lon-dlon< -180||lon+dlon>180||Math.abs(lat)+dlat>85)throw new IOException("Map area outside supported bounds");
        String bbox=String.format(Locale.US,"%.6f,%.6f,%.6f,%.6f",lat-dlat,lon-dlon,lat+dlat,lon+dlon);
        String query="[out:json][timeout:15];way[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$\"]("+bbox+");out geom("+bbox+");";
        byte[] body=("data="+URLEncoder.encode(query,"UTF-8")).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c=(HttpURLConnection)new URL(ENDPOINT).openConnection();connection=c;
        try{if(closed)throw new IOException("Closed");c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(22000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("User-Agent","GLACIER-NAV/0.5.6 (personal prototype)");c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");c.setFixedLengthStreamingMode(body.length);try(OutputStream out=c.getOutputStream()){out.write(body);}if(c.getResponseCode()!=200)throw new IOException("Road HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){bytes+=n;if(out.size()+n>maxResponse||bytes>40L*1024*1024)throw new IOException("Road response limit");out.write(buf,0,n);}return parse(new JSONObject(out.toString("UTF-8")),maxSegments);}
        }finally{connection=null;c.disconnect();}
    }
    static double[][] parse(JSONObject root,int maxSegments)throws JSONException{
        if(root.has("remark"))throw new JSONException("Incomplete Overpass response");JSONArray ways=root.getJSONArray("elements");List<double[]> result=new ArrayList<>();
        for(int i=0;i<ways.length();i++){JSONObject w=ways.optJSONObject(i);if(w==null||!"way".equals(w.optString("type")))continue;JSONArray g=w.optJSONArray("geometry");if(g==null)continue;
            JSONObject tags=w.optJSONObject("tags");String kind=tags==null?"":tags.optString("highway");double major=kind.matches("(motorway|trunk|primary|secondary|tertiary)(_link)?")?1:0;
            double lastLon=Double.NaN,lastLat=Double.NaN;
            for(int j=0;j<g.length();j++){JSONObject p=g.optJSONObject(j);double lon=p==null?Double.NaN:p.optDouble("lon"),lat=p==null?Double.NaN:p.optDouble("lat");
                // Null/missing nodes delimit segments. Do not join across gaps.
                double[] s={lastLon,lastLat,lon,lat,major};if(RoadGeometry.valid(s)){if(result.size()>=maxSegments)throw new JSONException("Road geometry limit");result.add(s);}lastLon=lon;lastLat=lat;}
        }return result.toArray(new double[0][]);
    }
    private void loadArea(){
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(areaFile.openRead()))){OfflineRoadStore.Area a=OfflineRoadStore.read(in);if(a.fresh(System.currentTimeMillis())){savedArea=a;offlineStatus="Saved area ready · "+a.segments.length+" segments";}else{areaFile.delete();offlineStatus="Saved area expired";}}
        catch(FileNotFoundException e){offlineStatus="No saved area";}catch(Exception e){offlineStatus="Saved area unreadable · download again";}
    }
    synchronized String downloadArea(){
        Location l=fix;if(closed)return "Start live sharing first";if(downloading)return "Download already running";
        if(!RouteEngine.fresh(l))return "Wait for an accurate GPS fix";
        long now=SystemClock.elapsedRealtime();if(now-lastManual<600000)return "Wait 10 minutes between area downloads";
        if(requests>=MAX_REQUESTS||bytes>=32L*1024*1024)return "Download budget reached for this session";
        lastManual=now;downloading=true;offlineStatus="Downloading 10 × 10 km road area…";
        final double lon=l.getLongitude(),lat=l.getLatitude();
        try{executor.execute(()->{FileOutputStream f=null;try{if(closed)return;requests++;lastAttempt=SystemClock.elapsedRealtime();double[][] roads=fetch(lon,lat,OfflineRoadStore.HALF_WIDTH,8*1024*1024,OfflineRoadStore.MAX);if(closed)return;
            if(roads.length==0)throw new IOException("Empty area");OfflineRoadStore.Area a=new OfflineRoadStore.Area(lon,lat,System.currentTimeMillis(),roads);f=areaFile.startWrite();DataOutputStream out=new DataOutputStream(new BufferedOutputStream(f));OfflineRoadStore.write(out,a);out.flush();areaFile.finishWrite(f);f=null;savedArea=a;offlineStatus="Saved area ready · "+roads.length+" segments";
        }catch(Exception e){if(f!=null)areaFile.failWrite(f);offlineStatus="Download failed · previous saved area retained";}finally{downloading=false;}});}catch(RejectedExecutionException e){downloading=false;offlineStatus="Sharing stopped";}
        return offlineStatus;
    }
    synchronized String clearArea(){if(downloading)return "Finish the download before clearing";if(closed)return "Start live sharing first";try{executor.execute(()->{areaFile.delete();savedArea=null;offlineStatus="Saved area cleared";});return "Clearing saved area";}catch(RejectedExecutionException e){return "Sharing stopped";}}
    void attach(JSONObject frame,double lon,double lat)throws JSONException{
        OfflineRoadStore.Area area=savedArea;
        if(area!=null&&area.covers(lon,lat,System.currentTimeMillis())){RoadFrames.attach(frame,RoadGeometry.nearby(area.segments,lon,lat));frame.put("roadsState","Saved roads · limited area");frame.put("savedRoads",true);return;}
        Cache old=cache;long now=SystemClock.elapsedRealtime();
        if(old==null||now-old.time>MAX_AGE_MS||old.distance(lon,lat)>1150){frame.put("roadsState",status);return;}
        RoadFrames.attach(frame,RoadGeometry.nearby(old.segments,lon,lat));
        frame.put("roadsState",frame.optJSONArray("roads").length()>0?"Nearby roads · limited area":"No nearby roads returned");
    }
}
