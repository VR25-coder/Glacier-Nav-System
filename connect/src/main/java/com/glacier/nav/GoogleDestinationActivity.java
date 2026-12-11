package com.glacier.nav;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.location.Location;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.*;
import com.google.android.gms.maps.model.*;
import java.util.Locale;

/** Separate Google map picker. Only the rider-confirmed point is returned, never map tiles or a Google route. */
public class GoogleDestinationActivity extends Activity {
    private MapView mapView;
    private GoogleMap map;
    private LatLng chosen;
    private Marker marker;
    private TextView info;
    private Button confirm;
    static boolean hasKey(Context c){try{ApplicationInfo a=c.getPackageManager().getApplicationInfo(c.getPackageName(),PackageManager.GET_META_DATA);String k=a.metaData==null?null:a.metaData.getString("com.google.android.geo.API_KEY");return k!=null&&!k.trim().isEmpty()&&!k.equals("YOUR_API_KEY");}catch(Exception e){return false;}}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle saved){super.onCreate(saved);setResult(RESULT_CANCELED);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff111318);root.setPadding(dp(12),dp(10),dp(12),dp(10));
        info=new TextView(this);info.setTextColor(0xfff4f5f6);info.setTextSize(16);info.setPadding(0,dp(8),0,dp(8));info.setText("Google Maps • tap a destination while parked");root.addView(info,new LinearLayout.LayoutParams(-1,-2));
        if(!hasKey(this)||GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)!=ConnectionResult.SUCCESS){info.setText("Google Maps is unavailable. Check the API key and Google Play services, or use the original map / coordinate entry.");Button back=new Button(this);back.setText("Back");back.setOnClickListener(v->finish());root.addView(back);setContentView(root);return;}
        try{mapView=new MapView(this);root.addView(mapView,new LinearLayout.LayoutParams(-1,0,1));mapView.onCreate(saved==null?null:saved.getBundle("map_state"));}catch(RuntimeException e){mapView=null;info.setText("Google Maps could not start. Return and use another picker.");Button back=new Button(this);back.setText("Back");back.setOnClickListener(v->finish());root.addView(back);setContentView(root);return;}
        confirm=new Button(this);confirm.setAllCaps(false);confirm.setText("Confirm selected location");confirm.setEnabled(false);confirm.setOnClickListener(v->{if(chosen==null)return;setResult(RESULT_OK,new Intent().putExtra("lat",chosen.latitude).putExtra("lon",chosen.longitude));finish();});root.addView(confirm,new LinearLayout.LayoutParams(-1,-2));
        Button cancel=new Button(this);cancel.setText("Cancel / use another picker");cancel.setOnClickListener(v->finish());root.addView(cancel,new LinearLayout.LayoutParams(-1,-2));setContentView(root);
        double lat=saved==null?Double.NaN:saved.getDouble("lat",Double.NaN),lon=saved==null?Double.NaN:saved.getDouble("lon",Double.NaN);if(DestinationInput.valid(lat,lon))chosen=new LatLng(lat,lon);
        mapView.getMapAsync(m->{if(isFinishing()||isDestroyed())return;map=m;map.getUiSettings().setZoomControlsEnabled(true);map.getUiSettings().setMapToolbarEnabled(false);LatLng center=chosen;
            if(center==null){double a=getIntent().getDoubleExtra("lat",Double.NaN),b=getIntent().getDoubleExtra("lon",Double.NaN);if(DestinationInput.valid(a,b))center=new LatLng(a,b);}
            Location f=PhoneService.recentFix;if(center==null&&f!=null&&DestinationInput.valid(f.getLatitude(),f.getLongitude()))center=new LatLng(f.getLatitude(),f.getLongitude());
            if(saved==null||chosen!=null)map.moveCamera(CameraUpdateFactory.newLatLngZoom(center==null?new LatLng(20.5937,78.9629):center,center==null?5f:14f));
            map.setOnMapClickListener(this::choose);map.setOnMapLongClickListener(this::choose);if(chosen!=null)choose(chosen);
        });
    }
    private void choose(LatLng p){if(!DestinationInput.valid(p.latitude,p.longitude)){info.setText("Choose a point within the supported routing area.");return;}chosen=p;if(marker!=null)marker.remove();marker=map.addMarker(new MarkerOptions().position(p).title("Selected destination"));info.setText(String.format(Locale.US,"Selected: %.6f, %.6f",p.latitude,p.longitude));confirm.setEnabled(true);}
    @Override protected void onStart(){super.onStart();if(mapView!=null)mapView.onStart();}
    @Override protected void onResume(){super.onResume();if(mapView!=null)mapView.onResume();}
    @Override protected void onPause(){if(mapView!=null)mapView.onPause();super.onPause();}
    @Override protected void onStop(){if(mapView!=null)mapView.onStop();super.onStop();}
    @Override protected void onDestroy(){if(mapView!=null)mapView.onDestroy();super.onDestroy();}
    @Override public void onLowMemory(){super.onLowMemory();if(mapView!=null)mapView.onLowMemory();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(mapView!=null){Bundle b=new Bundle();mapView.onSaveInstanceState(b);out.putBundle("map_state",b);}if(chosen!=null){out.putDouble("lat",chosen.latitude);out.putDouble("lon",chosen.longitude);}}
}
