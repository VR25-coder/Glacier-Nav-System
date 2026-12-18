package com.glacier.nav;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import org.json.*;
import java.util.*;

/** Lightweight receiver: render route vertices on Canvas with a smoothly animated GPS camera. */
final class RideScreen extends FrameLayout {
    // Still used by the Admin map destination picker; the Nav screen needs no tiles.
    static final String STYLE_URL="https://tiles.openfreemap.org/styles/liberty";
    final DashboardView dash; final VectorView mapPanel; final FrameLayout mapContainer; final FullMapView full; final android.widget.ImageView mirrorView;
    RideScreen(Context c,boolean useFullMap){super(c);dash=new DashboardView(c);addView(dash,new LayoutParams(-1,-1));mapContainer=new FrameLayout(c);mapContainer.setVisibility(INVISIBLE);addView(mapContainer,new LayoutParams(1,1));mapPanel=new VectorView(c);full=useFullMap?new FullMapView(c,mapPanel):null;if(full!=null)mapContainer.addView(full,new LayoutParams(-1,-1));mapContainer.addView(mapPanel,new LayoutParams(-1,-1));mirrorView=new android.widget.ImageView(c);mirrorView.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);mirrorView.setBackgroundColor(0xff000000);mirrorView.setVisibility(GONE);mirrorView.setContentDescription("Live Google Maps screen mirror");mapContainer.addView(mirrorView,new LayoutParams(-1,-1));}
    void mirror(Bitmap b){mapContainer.setVisibility(VISIBLE);mirrorView.setImageBitmap(b);mirrorView.setVisibility(VISIBLE);}
    void clearMirror(){mirrorView.setVisibility(GONE);mirrorView.setImageDrawable(null);}
    void frame(JSONObject j){dash.update(j);if(!j.optBoolean("mirrorActive"))clearMirror();if(j.optBoolean("routeMode")){mapContainer.setVisibility(VISIBLE);mapPanel.frame(j);if(full!=null)full.frame(j);}else{mapPanel.clear();if(full!=null)full.clear();mapContainer.setVisibility(INVISIBLE);}}
    void waiting(String s){clearMirror();dash.waiting(s);mapPanel.clear();if(full!=null)full.clear();mapContainer.setVisibility(INVISIBLE);}
    @Override protected void onSizeChanged(int w,int he,int ow,int oh){super.onSizeChanged(w,he,ow,oh);if(w<1||he<1)return;float logical=Math.max(640,Math.min(820,360f*w/he)),scale=Math.min(w/logical,he/360f),ox=(w-logical*scale)/2,oy=(he-360*scale)/2;LayoutParams p=new LayoutParams(Math.max(1,Math.round((logical-22)*scale)),Math.max(1,Math.round(196*scale)));p.leftMargin=Math.round(ox+11*scale);p.topMargin=Math.round(oy+102*scale);mapContainer.setLayoutParams(p);}
    void start(){if(full!=null)full.start();} void resume(){mapPanel.invalidate();if(full!=null)full.resume();} void pause(){if(full!=null)full.pause();} void stop(){if(full!=null)full.stop();} void dispose(){clearMirror();if(full!=null)full.dispose();mapPanel.clear();dash.dispose();} void lowMemory(){if(full!=null)full.lowMemory();}

    static final class VectorView extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final Path path=new Path();JSONObject current;double[][] geometry=new double[0][], roads=new double[0][];String routeId="";
        final SmoothCamera camera=new SmoothCamera();long lastFrame;
        VectorView(Context c){super(c);setContentDescription("Geographic route and nearby roads. Limited map area.");}
        void clear(){current=null;geometry=new double[0][];roads=new double[0][];routeId="";camera.clear();lastFrame=0;invalidate();}
        void frame(JSONObject j){long now=SystemClock.elapsedRealtime();String id=j.optString("routeId");boolean changed=!routeId.equals(id);boolean wasFresh=lastFrame>0&&now-lastFrame<=5000;current=j;lastFrame=now;roads=RoadFrames.decode(j.optJSONArray("roads"));
            if(changed){geometry=new double[0][];routeId=id;}JSONArray a=j.optJSONArray("geometry");if(a!=null){ArrayList<double[]> g=new ArrayList<>();for(int i=0;i<Math.min(a.length(),VectorRoute.MAX_POINTS);i++){JSONArray q=a.optJSONArray(i);if(q==null)continue;double lon=q.optDouble(0),lat=q.optDouble(1);if(Double.isFinite(lon)&&Double.isFinite(lat)&&Math.abs(lon)<=180&&Math.abs(lat)<=85)g.add(new double[]{lon,lat});}geometry=g.toArray(new double[0][]);}
            double lat=j.optDouble("lat"),lon=j.optDouble("lon");boolean valid=j.optBoolean("gpsValid")&&Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=85&&Math.abs(lon)<=180;
            if(!valid){camera.clear();invalidate();return;}
            double bearing=j.optDouble("bearing",Double.NaN);double zoom=VectorRoute.clamp(j.optDouble("ahead",300),200,750);
            boolean reset=!camera.initialized||!wasFresh||changed;
            if(!reset)zoom=SmoothCamera.stableZoom(zoom,camera.toZoom);
            camera.update(lon,lat,bearing,zoom,j.optBoolean("mapMatched")&&!j.optBoolean("navWaiting"),geometry,reset,now);invalidate();
        }
        void text(Canvas c,String s,float x,float y,float size,int color,boolean bold){p.setStyle(Paint.Style.FILL);p.setColor(color);p.setTextSize(size);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));c.drawText(s,x,y,p);}
        void stroke(Canvas c,Path q,int color,float width){p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(width);p.setColor(color);c.drawPath(q,p);p.setStyle(Paint.Style.FILL);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();if(w<1||h<1)return;float u=h/196f;long now=SystemClock.elapsedRealtime();boolean fresh=current!=null&&now-lastFrame<=5000;boolean day=Calendar.getInstance().get(Calendar.HOUR_OF_DAY)>=6&&Calendar.getInstance().get(Calendar.HOUR_OF_DAY)<18;int ink=day?0xff162333:0xffe5f1fc;boolean waiting=fresh&&current.optBoolean("navWaiting");
            c.drawColor(day?0xffe9eef1:0xff0d1824);
            boolean preview=fresh&&SavedMapPreview.validViewport(current.optBoolean("mapPreview"),current.optBoolean("gpsValid"),current.optDouble("previewLon"),current.optDouble("previewLat"),roads.length);
            if(!fresh||(!camera.initialized&&!preview)){text(c,!fresh?"Connection lost":"Waiting for accurate GPS",12*u,66*u,19*u,ink,true);text(c,fresh?current.optString("gpsState","Live GPS unavailable"):"Live route unavailable",12*u,88*u,11*u,ink,false);if(fresh){text(c,current.optString("roadsState","No saved roads received"),12*u,107*u,10*u,ink,false);postInvalidateDelayed(250);}return;}
            double t=preview?1:camera.fraction(now);double[] pos=preview?new double[]{current.optDouble("previewLon"),current.optDouble("previewLat")}:camera.position(now);double lon=pos[0],lat=pos[1],bearing=preview?0:camera.bearing(now),ahead=preview?900:camera.zoom(now);
            float cx=w*.50f,cy=h*(preview?.50f:.73f);double scale=h*.64/ahead;
            // Actual OSM context, projected with the same animated camera as the route.
            for(double[] road:roads){double[] a=VectorRoute.offset(road[0],road[1],lon,lat),b=VectorRoute.offset(road[2],road[3],lon,lat);a=VectorRoute.rotate(a[0],a[1],bearing);b=VectorRoute.rotate(b[0],b[1],bearing);path.reset();path.moveTo((float)(cx+a[0]*scale),(float)(cy-a[1]*scale));path.lineTo((float)(cx+b[0]*scale),(float)(cy-b[1]*scale));stroke(c,path,day?0xffc3c9ca:0xff263746,(road[4]>0?8f:5f)*u);stroke(c,path,day?(road[4]>0?0xfffdf0ce:0xfff9faf9):(road[4]>0?0xff607480:0xff415461),(road[4]>0?6f:3.6f)*u);}
            if(preview){
                // Never draw a live marker, route arrow, turn distance or ETA on a static preview.
                p.setStyle(Paint.Style.FILL);p.setColor(day?0xeef5f7fa:0xee0d1824);c.drawRoundRect(5*u,3*u,Math.min(w-5*u,280*u),40*u,4*u,4*u,p);
                text(c,"SAVED MAP PREVIEW · NORTH UP",10*u,16*u,12*u,ink,true);
                text(c,"GPS unavailable · not your live position",10*u,31*u,10*u,ink,false);
                text(c,"© OpenStreetMap contributors",9*u,h-5*u,8*u,ink,false);
                postInvalidateDelayed(250);return;
            }
            // Show traveled route in a muted color; highlight the actual road ahead.
            path.reset();for(int i=0;i<geometry.length;i++){double[] en=VectorRoute.offset(geometry[i][0],geometry[i][1],lon,lat),rot=VectorRoute.rotate(en[0],en[1],bearing);float x=(float)(cx+rot[0]*scale),y=(float)(cy-rot[1]*scale);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}
            if(geometry.length>=2){
                stroke(c,path,waiting?0xff53636f:day?0xffc5d4e4:0xff183e68,13*u);
                stroke(c,path,waiting?0xff667889:day?0xff869db6:0xff345a80,6*u);
                if(!waiting){
                    if(current.optBoolean("mapMatched")){
                        double[] lengths=RouteMath.cumulative(geometry);RouteMath.Match match=RouteMath.nearest(geometry,lengths,lon,lat,0,false);
                        if(match.off<4){path.reset();double[] q=VectorRoute.point(geometry,lengths,match.along),en=VectorRoute.offset(q[0],q[1],lon,lat),rot=VectorRoute.rotate(en[0],en[1],bearing);path.moveTo((float)(cx+rot[0]*scale),(float)(cy-rot[1]*scale));for(int i=1;i<geometry.length;i++)if(lengths[i]>match.along){en=VectorRoute.offset(geometry[i][0],geometry[i][1],lon,lat);rot=VectorRoute.rotate(en[0],en[1],bearing);path.lineTo((float)(cx+rot[0]*scale),(float)(cy-rot[1]*scale));}}
                    }
                    stroke(c,path,0xfff1f7ff,10*u);stroke(c,path,0xff2684ff,6.5f*u);
                }
            }else if(!current.optBoolean("alertsOnly"))text(c,"Calculating route…",12*u,63*u,16*u,ink,true);
            p.setColor(0x443080ff);c.drawCircle(cx,cy,15*u,p);p.setColor(0xff2179e8);c.drawCircle(cx,cy,9*u,p);if(camera.headingKnown){Path marker=new Path();marker.moveTo(cx,cy-12*u);marker.lineTo(cx-10*u,cy+10*u);marker.lineTo(cx,cy+5*u);marker.lineTo(cx+10*u,cy+10*u);marker.close();p.setColor(Color.WHITE);c.drawPath(marker,p);stroke(c,marker,0xff1765cf,1.3f*u);}else{p.setColor(Color.WHITE);c.drawCircle(cx,cy,4*u,p);}
            boolean demo=current.optBoolean("demo");text(c,demo?"DEMO ROUTE":current.optBoolean("alertsOnly")?(current.optBoolean("mapsActive")?"MAPS LIVE · GPS ONLY":"GPS LIVE · STREET MAP"):waiting?"ROUTE UPDATING":current.optBoolean("savedRoads")?"SAVED ROAD MAP":"VECTOR MAP  ·  "+(camera.headingKnown?"HEADING UP":"NORTH UP"),9*u,15*u,10*u,ink,true);
            double rem=current.optDouble("remaining",-1);long sec=current.optLong("etaSeconds",-1);if(!waiting&&rem>=0&&sec>=0){String eta=new java.text.SimpleDateFormat("h:mm a",Locale.US).format(new Date(System.currentTimeMillis()+sec*1000));text(c,RouteMath.distance(rem)+"  ·  ~"+Math.round(sec/60d)+" min  ·  "+eta,9*u,30*u,10*u,ink,false);}else if(!waiting&&!current.optString("mapsTripSummary").isEmpty()){text(c,current.optString("mapsTripSummary"),9*u,30*u,10*u,ink,false);}
            text(c,demo?"Simulated data":"© OpenStreetMap contributors · OSRM",9*u,h-5*u,8*u,ink,false);
            if(!demo&&roads.length==0)text(c,"Road layer · "+current.optString("roadsState","Nearby roads unavailable"),9*u,45*u,9*u,ink,false);
            // Interpolate only between real fixes; never extrapolate. Refresh stale-state independently.
            if(t<1)postInvalidateDelayed(33);else postInvalidateDelayed(200);
        }
    }
}
