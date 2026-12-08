package com.glacier.nav;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.*;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.*;
import org.maplibre.android.style.layers.*;
import org.maplibre.android.style.sources.GeoJsonSource;
import static org.maplibre.android.style.layers.PropertyFactory.*;

/** Native map in the existing dashboard's middle panel, all other UI retained. */
final class RideScreen extends FrameLayout {
    static final String STYLE_URL="https://tiles.openfreemap.org/styles/liberty";
    static final String EMPTY="{\"type\":\"FeatureCollection\",\"features\":[]}";
    final DashboardView dash;final FrameLayout mapPanel;MapView mapView;MapLibreMap map;GeoJsonSource routeSource,positionSource;TextView overlay,credit;String routeId="",geometry="";JSONObject current;boolean disposed,started,resumed,styleReady,everCamera,headingKnown,routeShown;String loadedStyle="";float lastBearing;long lastFrame;
    final Handler h=new Handler(Looper.getMainLooper());final Runnable tick=new Runnable(){public void run(){if(!disposed){if(lastFrame>0&&SystemClock.elapsedRealtime()-lastFrame>5000)hideMap();h.postDelayed(this,500);}}};
    RideScreen(Context c){super(c);dash=new DashboardView(c);addView(dash,new LayoutParams(-1,-1));mapPanel=new FrameLayout(c);mapPanel.setBackgroundColor(0xff102331);mapPanel.setVisibility(INVISIBLE);addView(mapPanel,new LayoutParams(1,1));h.post(tick);}
    void createMap(){if(mapView!=null||disposed)return;try{
        MapLibre.getInstance(getContext());mapView=new MapView(getContext(),MapLibreMapOptions.createFromAttributes(getContext()).textureMode(true));mapPanel.addView(mapView,new LayoutParams(-1,-1));
        overlay=new TextView(getContext());overlay.setTextColor(Color.WHITE);overlay.setBackgroundColor(0xdd15232e);overlay.setTextSize(11);overlay.setPadding(8,3,8,3);LayoutParams op=new LayoutParams(-2,-2,Gravity.TOP|Gravity.LEFT);mapPanel.addView(overlay,op);overlay.setText("Loading map…");
        credit=new TextView(getContext());credit.setText("© OpenStreetMap contributors · OpenFreeMap · OpenMapTiles");credit.setTextColor(Color.WHITE);credit.setTextSize(9);credit.setBackgroundColor(0xc018222e);credit.setPadding(4,1,4,1);LayoutParams cp=new LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.LEFT);cp.bottomMargin=2;mapPanel.addView(credit,cp);credit.setOnClickListener(v->new android.app.AlertDialog.Builder(getContext()).setTitle("Map credits").setMessage("© OpenStreetMap contributors\nhttps://www.openstreetmap.org/copyright\nOpenFreeMap / OpenMapTiles\nhttps://openfreemap.org/").setPositiveButton("OK",null).show());
        mapView.onCreate(null);if(started)mapView.onStart();if(resumed)mapView.onResume();mapView.getMapAsync(m->{if(disposed)return;map=m;map.getUiSettings().setAllGesturesEnabled(false);loadStyle();});
    }catch(RuntimeException e){if(overlay!=null)overlay.setText("Map renderer unavailable");}}
    static String styleNow(){int hour=java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);return hour>=6&&hour<18?STYLE_URL:"https://tiles.openfreemap.org/styles/dark";}
    void loadStyle(){if(map==null||disposed)return;loadedStyle=styleNow();styleReady=false;everCamera=false;overlay.setText("Loading map…");map.setStyle(new Style.Builder().fromUri(loadedStyle),style->{if(disposed)return;routeSource=new GeoJsonSource("glacier-route",EMPTY);positionSource=new GeoJsonSource("glacier-pos",EMPTY);style.addSource(routeSource);style.addSource(positionSource);style.addLayer(new LineLayer("glacier-outline","glacier-route").withProperties(lineColor(0xfff0f8ff),lineWidth(9f),lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)));style.addLayer(new LineLayer("glacier-blue","glacier-route").withProperties(lineColor(0xff197bff),lineWidth(6f),lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)));style.addImage("glacier-arrow",marker());style.addImage("glacier-dot",dot());style.addLayer(new SymbolLayer("glacier-marker","glacier-pos").withProperties(iconImage(org.maplibre.android.style.expressions.Expression.get("icon")),iconSize(.85f),iconAllowOverlap(true),iconIgnorePlacement(true)));styleReady=true;routeShown=false;render(true);});}
    static Bitmap dot(){Bitmap b=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(3);p.setColor(0x552b83ff);c.drawCircle(24,24,22,p);p.setColor(Color.WHITE);c.drawCircle(24,24,12,p);p.setColor(0xff126af0);c.drawCircle(24,24,9,p);return b;}
    static Bitmap marker(){Bitmap b=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);Paint p=new Paint(3);p.setColor(0x552b83ff);c.drawCircle(24,24,22,p);p.setColor(0xff126af0);c.drawCircle(24,24,17,p);Path path=new Path();path.moveTo(24,8);path.lineTo(12,34);path.lineTo(24,28);path.lineTo(36,34);path.close();p.setColor(Color.WHITE);c.drawPath(path,p);return b;}
    void frame(JSONObject j){dash.update(j);current=j;lastFrame=SystemClock.elapsedRealtime();if(!j.optBoolean("routeMode")){routeId="";geometry="";hideMap();return;}String id=j.optString("routeId");if(!id.equals(routeId)){routeId=id;geometry="";if(styleReady){routeSource.setGeoJson(EMPTY);routeShown=false;}}JSONArray a=j.optJSONArray("geometry");if(a!=null&&a.length()>=2){geometry=a.toString();if(styleReady)updateRoute();}if(!j.optBoolean("gpsValid")){hideMap();return;}mapPanel.setVisibility(VISIBLE);createMap();if(map!=null&&!loadedStyle.equals(styleNow()))loadStyle();render(false);}
    void updateRoute(){if(!styleReady)return;routeShown=!geometry.isEmpty()&&current!=null&&!current.optBoolean("navWaiting");if(!routeShown)routeSource.setGeoJson(EMPTY);else routeSource.setGeoJson("{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":"+geometry+"}}");}
    void render(boolean reload){if(disposed||!styleReady||current==null||!current.optBoolean("routeMode")||!current.optBoolean("gpsValid")||SystemClock.elapsedRealtime()-lastFrame>5000)return;if(reload||routeShown!=(!geometry.isEmpty()&&!current.optBoolean("navWaiting")))updateRoute();double lat=current.optDouble("lat"),lon=current.optDouble("lon");if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>85||Math.abs(lon)>180)return;
        if(current.has("bearing")){lastBearing=(float)current.optDouble("bearing",0);headingKnown=true;}positionSource.setGeoJson("{\"type\":\"Feature\",\"properties\":{\"icon\":\""+(headingKnown?"glacier-arrow":"glacier-dot")+"\"},\"geometry\":{\"type\":\"Point\",\"coordinates\":["+lon+","+lat+"]}}");CameraPosition pos=new CameraPosition.Builder().target(new LatLng(lat,lon)).zoom(17).bearing(lastBearing).tilt(0).build();if(everCamera)map.animateCamera(CameraUpdateFactory.newCameraPosition(pos),650);else{map.moveCamera(CameraUpdateFactory.newCameraPosition(pos));everCamera=true;}
        double rem=current.optDouble("remaining",-1);long sec=current.optLong("etaSeconds",-1);String state=current.optBoolean("navWaiting")?"Route updating · check primary phone":rem>=0&&sec>=0?RouteMath.distance(rem)+" · ~"+Math.round(sec/60d)+" min · ETA "+new java.text.SimpleDateFormat("h:mm a",java.util.Locale.US).format(new java.util.Date(System.currentTimeMillis()+sec*1000)):"Live GPS · route pending";overlay.setText(state);
    }
    void hideMap(){mapPanel.setVisibility(INVISIBLE);everCamera=false;headingKnown=false;lastBearing=0;}
    void waiting(String s){dash.waiting(s);current=null;lastFrame=0;routeId="";geometry="";if(styleReady){routeSource.setGeoJson(EMPTY);positionSource.setGeoJson(EMPTY);}hideMap();}
    @Override protected void onSizeChanged(int w,int he,int ow,int oh){super.onSizeChanged(w,he,ow,oh);if(w<1||he<1)return;float logical=Math.max(640,Math.min(820,360f*w/he)),scale=Math.min(w/logical,he/360f),ox=(w-logical*scale)/2,oy=(he-360*scale)/2;LayoutParams p=new LayoutParams(Math.max(1,Math.round((logical-22)*scale)),Math.max(1,Math.round(126*scale)));p.leftMargin=Math.round(ox+11*scale);p.topMargin=Math.round(oy+141*scale);mapPanel.setLayoutParams(p);}
    void start(){if(!started){started=true;if(mapView!=null)mapView.onStart();}}void resume(){if(!resumed){resumed=true;if(mapView!=null)mapView.onResume();}}void pause(){if(resumed){resumed=false;if(mapView!=null)mapView.onPause();}}void stop(){if(started){started=false;if(mapView!=null)mapView.onStop();}}
    void dispose(){if(disposed)return;disposed=true;h.removeCallbacks(tick);dash.dispose();pause();stop();if(mapView!=null)mapView.onDestroy();}
    void lowMemory(){if(mapView!=null)mapView.onLowMemory();}
}
