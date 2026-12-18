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
    final File corridorDir;
    volatile List<OfflineRoadStore.Area> corridor=Collections.emptyList();
    volatile String corridorStatus="No journey selected";
    volatile RouteEngine.Route plannedRoute;
    RouteEngine.Route processedRoute; CorridorPlan plan; int tileIndex; 
    void plan(RouteEngine.Route route){plannedRoute=route;}
    volatile OfflineRoadStore.Area savedArea;
    volatile String offlineStatus="Checking saved area";
    volatile boolean downloading;
    long lastManual=-600000;
    NearbyRoads(Context context){areaFile=new AtomicFile(new File(context.getFilesDir(),"offline-roads-v1.bin"));corridorDir=new File(context.getFilesDir(),"journey-roads-v1");executor.execute(()->{loadArea();loadCorridor();});executor.scheduleWithFixedDelay(()->{try{tick();}catch(Exception e){status="Nearby roads unavailable";}},0,3,TimeUnit.SECONDS);}
    void location(Location l){fix=new Location(l);}
    void close(){closed=true;HttpURLConnection c=connection;if(c!=null)c.disconnect();executor.shutdownNow();}
    void tick(){
        if(closed||downloading)return;
        if(plannedRoute!=processedRoute){processedRoute=plannedRoute;plan=processedRoute==null?null:CorridorPlan.build(processedRoute.points,processedRoute.cum);tileIndex=0;}
        if(plan!=null&&tileIndex<plan.centers.length){if(prefetch())return;}
        Location l=fix;if(!RouteEngine.fresh(l))return;
        double lon=l.getLongitude(),lat=l.getLatitude();long now=SystemClock.elapsedRealtime();
        if(!RoadGeometry.coordinate(lon,lat))return;if(savedAt(lon,lat)!=null)return;Cache old=cache;
        if(old!=null&&now-old.time<MAX_AGE_MS&&old.distance(lon,lat)<500)return;
        if(requests>=MAX_REQUESTS||bytes>=40L*1024*1024){status="Nearby road download limit reached";return;}
        if(now-lastAttempt<MIN_REQUEST_MS||now<retryAfter)return;
        lastAttempt=now;requests++;status="Updating nearby roads";
        try{double[][] roads=fetch(lon,lat,1600,MAX_RESPONSE,MAX_SEGMENTS);if(!closed){cache=new Cache(lon,lat,SystemClock.elapsedRealtime(),roads);status=roads.length>0?"Nearby roads loaded":"No nearby roads returned";}}
        catch(Exception e){retryAfter=SystemClock.elapsedRealtime()+180000;status="Nearby roads unavailable · retry later";}
    }
    private void loadCorridor(){
        File[] files=corridorDir.listFiles((d,n)->n.endsWith(".bin"));if(files==null)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());List<OfflineRoadStore.Area> list=new ArrayList<>();
        for(File file:files){if(list.size()>=CorridorPlan.MAX_TILES){new AtomicFile(file).delete();continue;}try(DataInputStream in=new DataInputStream(new BufferedInputStream(new AtomicFile(file).openRead()))){OfflineRoadStore.Area a=OfflineRoadStore.read(in);if(a.fresh(System.currentTimeMillis()))list.add(a);else new AtomicFile(file).delete();}catch(Exception e){new AtomicFile(file).delete();}}
        corridor=Collections.unmodifiableList(list);if(!list.isEmpty())corridorStatus="Saved journey roads available · "+list.size()+" areas";
    }
    private OfflineRoadStore.Area savedAt(double lon,double lat){long now=System.currentTimeMillis();OfflineRoadStore.Area a=savedArea;if(a!=null&&a.covers(lon,lat,now))return a;OfflineRoadStore.Area best=null;double distance=Double.POSITIVE_INFINITY;for(OfflineRoadStore.Area b:corridor){if(CorridorPlan.covers(b,lon,lat,now,CorridorPlan.HALF)){double d=RouteMath.meters(new double[]{lon,lat},new double[]{b.lon,b.lat});if(d<distance){best=b;distance=d;}}}return best;}
    private boolean prefetch(){
        if(plan==null)return false;long now=System.currentTimeMillis();
        while(tileIndex<plan.centers.length){double[] p=plan.centers[tileIndex];boolean ready=CorridorPlan.coversTile(savedArea,p,now,OfflineRoadStore.HALF_WIDTH);if(!ready)for(OfflineRoadStore.Area a:corridor)if(CorridorPlan.coversTile(a,p,now,CorridorPlan.HALF)){ready=true;break;}if(!ready)break;tileIndex++;}
        if(tileIndex==plan.centers.length){finishPlan();return false;}
        if(requests>=MAX_REQUESTS||bytes>=32L*1024*1024){corridorStatus="Journey map partial · download budget reached";tileIndex=plan.centers.length;return false;}
        long elapsed=SystemClock.elapsedRealtime();corridorStatus="Journey map "+tileIndex+"/"+plan.centers.length+" · downloading in batches";
        if(elapsed-lastAttempt<MIN_REQUEST_MS||elapsed<retryAfter)return false;
        double[] p=plan.centers[tileIndex];requests++;lastAttempt=elapsed;
        try{double[][] roads=fetch(p[0],p[1],CorridorPlan.HALF,8*1024*1024,OfflineRoadStore.MAX);if(closed)return true;if(roads.length==0)throw new IOException("Empty area");OfflineRoadStore.Area a=new OfflineRoadStore.Area(p[0],p[1],System.currentTimeMillis(),roads);
            if(!corridorDir.exists()&&!corridorDir.mkdirs())throw new IOException("Cannot create journey cache");File file=new File(corridorDir,String.format(Locale.US,"%.6f_%.6f.bin",p[0],p[1]));AtomicFile atomic=new AtomicFile(file);FileOutputStream f=null;try{f=atomic.startWrite();DataOutputStream out=new DataOutputStream(new BufferedOutputStream(f));OfflineRoadStore.write(out,a);out.flush();atomic.finishWrite(f);f=null;}finally{if(f!=null)atomic.failWrite(f);}loadCorridor();
        }catch(Exception e){retryAfter=SystemClock.elapsedRealtime()+180000;corridorStatus="Journey area unavailable · partial map retained";}
        tileIndex++;if(tileIndex==plan.centers.length)finishPlan();return true;
    }
    private void finishPlan(){long now=System.currentTimeMillis();int ready=0;for(double[] p:plan.centers){boolean covered=CorridorPlan.coversTile(savedArea,p,now,OfflineRoadStore.HALF_WIDTH);if(!covered)for(OfflineRoadStore.Area a:corridor)if(CorridorPlan.coversTile(a,p,now,CorridorPlan.HALF)){covered=true;break;}if(covered)ready++;}corridorStatus=(plan.limited||ready<plan.centers.length?"Journey map partial":"Journey road corridor saved")+" · "+ready+"/"+plan.centers.length+" areas saved"+(plan.limited?" · route exceeds prototype range":"");}
    double[][] fetch(double lon,double lat,double halfWidth,int maxResponse,int maxSegments)throws Exception{
        double dlat=halfWidth/111320d,dlon=dlat/Math.max(.08,Math.cos(Math.toRadians(lat)));
        if(lon-dlon< -180||lon+dlon>180||Math.abs(lat)+dlat>85)throw new IOException("Map area outside supported bounds");
        String bbox=String.format(Locale.US,"%.6f,%.6f,%.6f,%.6f",lat-dlat,lon-dlon,lat+dlat,lon+dlon);
        String query="[out:json][timeout:15];way[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|service|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$\"]("+bbox+");out geom("+bbox+");";
        byte[] body=("data="+URLEncoder.encode(query,"UTF-8")).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c=(HttpURLConnection)new URL(ENDPOINT).openConnection();connection=c;
        try{if(closed)throw new IOException("Closed");c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(22000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("User-Agent","GLACIER-NAV/0.5.8 (personal prototype)");c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");c.setFixedLengthStreamingMode(body.length);try(OutputStream out=c.getOutputStream()){out.write(body);}if(c.getResponseCode()!=200)throw new IOException("Road HTTP "+c.getResponseCode());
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
    synchronized String clearArea(){if(downloading)return "Finish the download before clearing";if(closed)return "Start live sharing first";try{executor.execute(()->{areaFile.delete();savedArea=null;File[] files=corridorDir.listFiles();if(files!=null)for(File f:files)new AtomicFile(f).delete();corridor=Collections.emptyList();plan=null;processedRoute=plannedRoute;corridorStatus="Journey cache cleared";offlineStatus="Saved area cleared";});return "Clearing saved area";}catch(RejectedExecutionException e){return "Sharing stopped";}}
    private OfflineRoadStore.Area previewSource;
    private SavedMapPreview cachedPreview;
    private SavedMapPreview previewFor(OfflineRoadStore.Area area,long now){
        if(area==null||!area.fresh(now))return null;
        if(previewSource!=area){previewSource=area;cachedPreview=SavedMapPreview.create(area,now);}
        return cachedPreview;
    }
    // Send a saved-area viewport even before the first GPS fix. No synthetic live coordinates.
    void attachPreview(JSONObject frame)throws JSONException{
        long now=System.currentTimeMillis();
        SavedMapPreview preview=previewFor(savedArea,now);
        if(preview==null)for(OfflineRoadStore.Area a:corridor){preview=previewFor(a,now);if(preview!=null)break;}
        if(preview==null){frame.put("roadsState",offlineStatus);return;}
        frame.put("savedRoads",true);frame.put("mapPreview",true);
        frame.put("previewLon",preview.lon);frame.put("previewLat",preview.lat);
        frame.put("roadsState","Saved roads · GPS unavailable");
        RoadFrames.attach(frame,preview.roads);
    }
    void attach(JSONObject frame,double lon,double lat)throws JSONException{
        OfflineRoadStore.Area area=savedAt(lon,lat);
        if(area!=null){RoadFrames.attach(frame,RoadGeometry.nearby(area.segments,lon,lat));frame.put("roadsState",area==savedArea?"Saved local roads":"Saved journey roads");frame.put("savedRoads",true);return;}
        Cache old=cache;long now=SystemClock.elapsedRealtime();
        if(old==null||now-old.time>MAX_AGE_MS||old.distance(lon,lat)>1150){frame.put("roadsState",status);return;}
        RoadFrames.attach(frame,RoadGeometry.nearby(old.segments,lon,lat));
        frame.put("roadsState",frame.optJSONArray("roads").length()>0?"Nearby roads · limited area":"No nearby roads returned");
    }
}
