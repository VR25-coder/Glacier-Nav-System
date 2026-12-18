package com.glacier.nav;

import android.content.Context;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.view.View;
import android.widget.FrameLayout;
import org.json.JSONObject;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.*;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.*;
import org.maplibre.android.style.layers.*;
import org.maplibre.android.style.sources.GeoJsonSource;
import static org.maplibre.android.style.layers.PropertyFactory.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Optional real vector-tile map. The independent Canvas map remains usable during loading/failure. */
final class FullMapView extends FrameLayout {
    static final String EMPTY="{\"type\":\"FeatureCollection\",\"features\":[]}";
    final RideScreen.VectorView fallback;
    final Handler handler=new Handler(Looper.getMainLooper());
    final Overlay overlay;
    MapView nativeView; MapLibreMap map; GeoJsonSource route, ahead;
    boolean started,resumed,disposed,styleReady,positioned,rendered,failed;
    String styleUrl="",lastRoute="",lastAhead="";
    long nextAttempt,checkedAt,lastGeometryAt; boolean online;
    double lastLon=Double.NaN,lastLat=Double.NaN,lastBearing=Double.NaN,lastZoom=Double.NaN;
    final Runnable loop=new Runnable(){public void run(){if(!disposed&&resumed){long now=SystemClock.elapsedRealtime();try{refresh(now);}catch(RuntimeException e){fail();}handler.postDelayed(this,active(now)&&fallback.camera.fraction(now)<1?33:250);}}};
    FullMapView(Context c,RideScreen.VectorView fallback){super(c);this.fallback=fallback;overlay=new Overlay(c);}
    boolean active(long now){return fallback.current!=null&&!fallback.current.optBoolean("demo")&&!fallback.current.optBoolean("savedRoads")&&fallback.camera.initialized&&now-fallback.lastFrame<=5000;}
    boolean internet(long now){if(checkedAt==0||now-checkedAt>2000){checkedAt=now;try{ConnectivityManager cm=getContext().getSystemService(ConnectivityManager.class);Network n=cm.getActiveNetwork();NetworkCapabilities caps=n==null?null:cm.getNetworkCapabilities(n);online=caps!=null&&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);}catch(Exception e){online=false;}}return online;}
    String desiredStyle(){int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);return hour>=6&&hour<18?RideScreen.STYLE_URL:"https://tiles.openfreemap.org/styles/dark";}
    void frame(JSONObject j){if(!active(SystemClock.elapsedRealtime()))hide();else if(resumed&&nativeView==null)try{refresh(SystemClock.elapsedRealtime());}catch(RuntimeException e){fail();}}
    void clear(){hide();positioned=false;rendered=false;lastLon=Double.NaN;}
    void hide(){fallback.setVisibility(VISIBLE);}
    void fail(){failed=true;styleReady=false;rendered=false;positioned=false;nextAttempt=SystemClock.elapsedRealtime()+15000;hide();}
    void create(){if(nativeView!=null||disposed)return;MapLibre.getInstance(getContext());nativeView=new MapView(getContext(),MapLibreMapOptions.createFromAttributes(getContext()).textureMode(true));addView(nativeView,new LayoutParams(-1,-1));addView(overlay,new LayoutParams(-1,-1));nativeView.onCreate(null);nativeView.addOnDidFailLoadingMapListener(message->fail());nativeView.addOnDidFinishRenderingMapListener(fully->{if(fully&&styleReady&&positioned&&!failed)rendered=true;});if(started)nativeView.onStart();if(resumed)nativeView.onResume();nativeView.getMapAsync(m->{if(disposed)return;map=m;map.getUiSettings().setAllGesturesEnabled(false);map.getUiSettings().setCompassEnabled(false);try{loadStyle();}catch(RuntimeException e){fail();}});}
    void loadStyle(){if(map==null||disposed)return;styleUrl=desiredStyle();styleReady=false;failed=false;positioned=false;rendered=false;lastLon=Double.NaN;lastRoute="";lastAhead="";hide();map.setStyle(new Style.Builder().fromUri(styleUrl),style->{if(disposed||failed)return;try{
        route=new GeoJsonSource("glacier-travelled",EMPTY);ahead=new GeoJsonSource("glacier-ahead",EMPTY);style.addSource(route);style.addSource(ahead);
        style.addLayer(new LineLayer("glacier-base","glacier-travelled").withProperties(lineColor(0xff718ba5),lineWidth(5f),lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)));
        style.addLayer(new LineLayer("glacier-route-outline","glacier-ahead").withProperties(lineColor(0xfff2f8ff),lineWidth(10f),lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)));
        style.addLayer(new LineLayer("glacier-route-blue","glacier-ahead").withProperties(lineColor(0xff197bff),lineWidth(7f),lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)));styleReady=true;
    }catch(RuntimeException e){fail();}});}
    static String line(double[][] pts){return pts.length<2?EMPTY:"{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":"+VectorFrames.geometry(pts)+"}}";}
    void refresh(long now){if(!active(now)||!internet(now)){hide();rendered=false;positioned=false;return;}if(nativeView==null){if(now>=nextAttempt)create();return;}if(map==null)return;
        if(failed){if(now>=nextAttempt)loadStyle();return;}if(!desiredStyle().equals(styleUrl)){loadStyle();return;}if(!styleReady)return;
        double[] pos=fallback.camera.position(now);double bearing=fallback.camera.bearing(now),range=fallback.camera.zoom(now);double density=getResources().getDisplayMetrics().density;
        if(getWidth()<=0||getHeight()<=0)return;
        // Equivalent to the Canvas look-ahead scale, accounting for Web Mercator latitude and tile size.
        double metersPerDp=range/Math.max(1,getHeight()*.64/density);double zoom=VectorRoute.clamp(Math.log(40075016.686*Math.cos(Math.toRadians(pos[1]))/(512*metersPerDp))/Math.log(2),12,19);
        if(!positioned||Math.abs(RouteMath.lonDelta(pos[0]-lastLon))>1e-8||Math.abs(pos[1]-lastLat)>1e-8||Math.abs(RouteMath.lonDelta(bearing-lastBearing))>.02||Math.abs(zoom-lastZoom)>.002){
            map.moveCamera(CameraUpdateFactory.newCameraPosition(new CameraPosition.Builder().target(new LatLng(pos[1],pos[0])).bearing(bearing).zoom(zoom).tilt(0).padding(new double[]{0,getHeight()*.38,0,0}).build()));positioned=true;lastLon=pos[0];lastLat=pos[1];lastBearing=bearing;lastZoom=zoom;
        }
        JSONObject j=fallback.current;double[][] g=fallback.geometry;String base=line(g);if(!base.equals(lastRoute)){route.setGeoJson(base);lastRoute=base;}
        if(now-lastGeometryAt>=125||j.optBoolean("navWaiting")||lastAhead.isEmpty()){lastGeometryAt=now;String blue=EMPTY;if(!j.optBoolean("navWaiting")&&g.length>=2){double[][] upcoming=g;
            if(j.optBoolean("mapMatched")){double[] cum=RouteMath.cumulative(g);RouteMath.Match m=RouteMath.nearest(g,cum,pos[0],pos[1],0,false);if(m.off<4){ArrayList<double[]> points=new ArrayList<>();points.add(VectorRoute.point(g,cum,m.along));for(int i=1;i<g.length;i++)if(cum[i]>m.along)points.add(g[i]);upcoming=points.toArray(new double[0][]);}}
            blue=line(upcoming);}
        if(!blue.equals(lastAhead)){ahead.setGeoJson(blue);lastAhead=blue;}}
        fallback.setVisibility(rendered?INVISIBLE:VISIBLE);overlay.invalidate();
    }
    void start(){if(!started){started=true;if(nativeView!=null)nativeView.onStart();}}
    void resume(){if(!resumed&&!disposed){resumed=true;if(nativeView!=null)nativeView.onResume();handler.removeCallbacks(loop);handler.post(loop);}}
    void pause(){if(resumed){resumed=false;handler.removeCallbacks(loop);if(nativeView!=null)nativeView.onPause();}}
    void stop(){if(started){started=false;if(nativeView!=null)nativeView.onStop();}}
    void dispose(){if(disposed)return;disposed=true;pause();stop();if(nativeView!=null)nativeView.onDestroy();}
    void lowMemory(){if(nativeView!=null)nativeView.onLowMemory();}
    final class Overlay extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG); final Path marker=new Path();
        Overlay(Context c){super(c);setClickable(false);setFocusable(false);}
        void text(Canvas c,String s,float x,float y,float size,boolean bold){p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));p.setTextSize(size);c.drawText(s,x,y,p);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);if(!positioned||!rendered||!active(SystemClock.elapsedRealtime()))return;float u=getHeight()/196f;JSONObject j=fallback.current;
            android.graphics.PointF pt=map.getProjection().toScreenLocation(new LatLng(lastLat,lastLon));float x=pt.x,y=pt.y;p.setStyle(Paint.Style.FILL);p.setColor(0x552080ff);c.drawCircle(x,y,19*u,p);p.setColor(0xff146bdf);c.drawCircle(x,y,12*u,p);p.setColor(Color.WHITE);if(fallback.camera.headingKnown){marker.reset();marker.moveTo(x,y-14*u);marker.lineTo(x-10*u,y+11*u);marker.lineTo(x,y+6*u);marker.lineTo(x+10*u,y+11*u);marker.close();c.drawPath(marker,p);}else c.drawCircle(x,y,4*u,p);
            p.setColor(0xe6172736);c.drawRoundRect(8*u,8*u,185*u,44*u,6*u,6*u,p);text(c,j.optBoolean("alertsOnly")?(j.optBoolean("mapsActive")?"MAPS LIVE · GPS ONLY":"GPS LIVE · STREET MAP"):j.optBoolean("navWaiting")?"ROUTE UPDATING":"LIVE MAP · GPS",15*u,22*u,11*u,true);
            double rem=j.optDouble("remaining",-1);long sec=j.optLong("etaSeconds",-1);if(!j.optBoolean("navWaiting")&&rem>=0&&sec>=0){String eta=new SimpleDateFormat("h:mm a",Locale.US).format(new Date(System.currentTimeMillis()+sec*1000));text(c,RouteMath.distance(rem)+" · ~"+Math.round(sec/60d)+" min · "+eta,15*u,37*u,10*u,false);}else text(c,!j.optBoolean("navWaiting")&&!j.optString("mapsTripSummary").isEmpty()?j.optString("mapsTripSummary"):j.optBoolean("alertsOnly")?"No Google route geometry":"Position only / route pending",15*u,37*u,10*u,false);
            p.setColor(0xd6172736);c.drawRoundRect(8*u,getHeight()-16*u,249*u,getHeight()-2*u,3*u,3*u,p);text(c,"© OpenStreetMap · OpenFreeMap · OpenMapTiles",11*u,getHeight()-6*u,8*u,false);
        }
    }
}
