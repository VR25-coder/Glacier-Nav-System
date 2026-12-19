package com.glacier.nav;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;

/** One installed application; select Admin (sender) or Nav (receiver). */
@SuppressWarnings("MissingPermission")
public class ConnectActivity extends Activity {
    private static final int RED=0xffed1727, WHITE=0xfff4f5f6, MUTED=0xffaeb6c1, GREEN=0xff55e887;
    private boolean admin=true, demo=false, building=false;
    private Spinner picker;
    private List<BluetoothDevice> devices=new ArrayList<>();
    private TextView status, bluetoothStatus, diagnostics;
    private CheckBox caller;
    private Switch sharingSwitch;
    private boolean updatingSwitch;
    private DashboardView dashboard;
    private RideScreen rideScreen;
    private boolean wifi;
    private boolean mirrorPreferred;
    private Button ecoModeButton, mirrorModeButton;
    private WifiReceiver wifiReceiver;
    private TextView networkLabel,routeLabel;
    private Receiver receiver;
    private int adminPage=0;
    private long lastShareTap=-1000;
    private LinearLayout[] adminPanels;
    private Button[] adminTabs;
    private ScrollView adminScroll;
    private TextView adminReady,adminSummary,offlineLabel;
    private Button adminShareAction;
    private int shareGeneration; private boolean visible,pendingLivePermission;
    private final Handler h=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){updateStatus();h.postDelayed(this,500);}};
    private final Runnable localDemo=new Runnable(){public void run(){if(demo&&dashboard!=null){rideScreen.frame(VectorFrames.demo(SystemClock.elapsedRealtime()));h.postDelayed(this,1000);}}};
    @Override public void onCreate(Bundle b){super.onCreate(b);admin=getPreferences(0).getBoolean("admin_mode",true);wifi=getPreferences(0).getBoolean("wifi_mode",false);mirrorPreferred=getPreferences(0).getBoolean("mirror_preferred",false);showSetup();acceptShare(getIntent());}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);acceptShare(i);}
    private String pendingMapsUri;
    private static final int MIRROR_REQUEST=641;
    private void acceptShare(Intent i){
        if(i==null||!Intent.ACTION_SEND.equals(i.getAction()))return;
        String type=i.getType();if(type!=null&&!type.startsWith("text/"))return;
        CharSequence input=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        if((input==null||input.length()==0)&&i.getClipData()!=null&&i.getClipData().getItemCount()>0){
            ClipData.Item item=i.getClipData().getItemAt(0);input=item.getText();
            if(input==null&&item.getUri()!=null&&"https".equalsIgnoreCase(item.getUri().getScheme()))input=item.getUri().toString();
        }
        setIntent(new Intent(this,ConnectActivity.class));
        if(input==null||input.length()==0){Ui.toast(this,"No location text received. Paste the Maps link inside GLACIER.");return;}
        final String value=input.toString();final String subject=i.getStringExtra(Intent.EXTRA_SUBJECT);
        if(!admin){new android.app.AlertDialog.Builder(this).setTitle("Open Admin to navigate?")
            .setMessage("Use your primary phone to set destinations.")
            .setPositiveButton("Open Admin",(d,w)->{switchRole(true);resolveDestination(value,subject);}).setNegativeButton("Cancel",null).show();return;}
        resolveDestination(value,subject);
    }
    private void resolveDestination(String input){resolveDestination(input,null);}
    private void resolveDestination(String input,String subject){
        if(input==null||input.trim().isEmpty()||input.length()>8192){Ui.toast(this,"Enter one valid Maps link or coordinates.");return;}
        final int generation=++shareGeneration;adminTab(0);Ui.toast(this,"Resolving destination…");
        new Thread(()->{
            SharedDestination.Import attempt;
            try{attempt=SharedDestination.inspect(input,SharedDestination::redirect);}
            catch(Exception ex){attempt=new SharedDestination.Import(null,"","","Unsupported or ambiguous destination");}
            final SharedDestination.Import imported=attempt;
            h.post(()->{
                if(isFinishing()||isDestroyed()||generation!=shareGeneration||!admin)return;
                if(imported.point!=null){beginDestination(imported.point[0],imported.point[1]);return;}
                if(!imported.name.isEmpty()){searchDestination(imported.name);return;}
                String suggested=subject==null?"":subject.trim();
                if(suggested.length()>160||suggested.contains("://")||suggested.equalsIgnoreCase("Google Maps"))suggested="";
                if(suggested.isEmpty()){
                    String before=input.split("https://",2)[0].trim();
                    if(before.length()>=3&&before.length()<=160&&!before.contains("://"))suggested=before;
                }
                final String hint=suggested;
                android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(this).setTitle("Confirm shared destination")
                    .setMessage(imported.reason+". GLACIER cannot infer the pin from this link. Search and confirm the place or open the original link to copy the pin coordinates. Existing route preserved.")
                    .setPositiveButton("Search place",(w,y)->searchDestination(hint))
                    .setNegativeButton("Cancel",null);
                if(!imported.link.isEmpty())dialog.setNeutralButton("Open original Maps link",(w,y)->launchMaps(imported.link));
                else dialog.setNeutralButton("Paste coordinates",(w,y)->coordinateEntry());
                dialog.show();
            });
        },"glacier-share-link").start();
    }
    private void launchMaps(String uri){
        if(uri==null)return;
        Intent i=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(uri));i.setPackage("com.google.android.apps.maps");
        try{startActivity(i);}catch(ActivityNotFoundException e){Ui.toast(this,"Install or enable Google Maps.");}
    }
    private void selectMode(boolean mirror){
        mirrorPreferred=mirror;getPreferences(0).edit().putBoolean("mirror_preferred",mirror).apply();
        if(!mirror){MirrorService.stopFrames();stopService(new Intent(this,MirrorService.class));}
        updateModeLabel();
    }
    private void startEco(String launch){
        if(!admin)return;
        selectMode(false);
        if(PhoneService.demoSharing){Ui.toast(this,"Stop demo sharing first.");}
        else if(!PhoneService.sharing)startSharing(false);
        if(launch!=null)launchMaps(launch);
    }
    private void startGoogleAlerts(){
        if(!admin)return;
        if(PhoneService.demoSharing){Ui.toast(this,"Stop demo sharing first.");return;}
        if(!RideNotifications.available){
            new android.app.AlertDialog.Builder(this).setTitle("Notification access required")
                .setMessage("Enable GLACIER NAV in Android Notification access, then return and select Use Google Maps directions again. Google Maps provides available turn alerts, not its full route geometry.")
                .setPositiveButton("Open notification access",(x,y)->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
                .setNegativeButton("Cancel",null).show();return;
        }
        new android.app.AlertDialog.Builder(this).setTitle("Use Google Maps live directions?")
            .setMessage("Switches away from the independent GLACIER route. Google Maps turn notifications and primary GPS will update the dashboard. Google route geometry is not available; nearby streets remain visible.")
            .setPositiveButton("Open Google Maps",(x,y)->{
                RouteEngine.target=null;RouteEngine.status="Google Maps alerts mode";if(PhoneService.activeRoads!=null)PhoneService.activeRoads.plan(null);
                PhoneService.navigationPulse.signal();startEco("geo:0,0");
            }).setNegativeButton("Cancel",null).show();
    }
    private void updateModeLabel(){
        if(routeLabel==null)return;
        String status;
        if(!mirrorPreferred)status=RouteEngine.target!=null?"GLACIER route · "+RouteEngine.status+" · "+(PhoneService.sharing?"sharing active":"start live sharing"):"Eco · "+(PhoneService.sharing&&!PhoneService.demoSharing?"live GPS":"ready to start");
        else if(MirrorService.active)status=MirrorService.connected?"App mirror · dashboard connected":"App mirror · waiting for Wi-Fi dashboard";
        else status="App mirror selected · not capturing (Eco map fallback)";
        if(!mirrorPreferred&&RouteEngine.target==null&&PhoneService.sharing&&!PhoneService.demoSharing)status=RideNotifications.available?"Eco · GPS + available Google Maps directions":"Eco · GPS · enable Notification access for Maps and music";
        if(!status.contentEquals(routeLabel.getText()))routeLabel.setText(status);
        if(ecoModeButton!=null)ecoModeButton.setSelected(!mirrorPreferred);
        if(mirrorModeButton!=null)mirrorModeButton.setSelected(mirrorPreferred);
    }
    private void requestMirror(String launch){
        if(!admin)return;
        selectMode(true);
        if(!NavMode.appCaptureSupported(Build.VERSION.SDK_INT)){selectMode(false);Ui.toast(this,"App-only sharing requires supported Android 14 or newer. Eco mode selected.");startEco(launch);return;}
        if(MirrorService.active){if(launch!=null)launchMaps(launch);else Ui.toast(this,"Mirroring active. Return to Google Maps.");return;}
        if(!wifi||!validWifiKey()){Ui.toast(this,"Set up the private Wi-Fi link on both phones to mirror Google Maps.");if(launch!=null)launchMaps(launch);else adminTab(1);return;}
        if(PhoneService.demoSharing){Ui.toast(this,"Stop demo sharing first.");if(launch!=null)launchMaps(launch);return;}
        if(!PhoneService.sharing){
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED||
                !getSystemService(android.location.LocationManager.class).isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)||
                (caller!=null&&caller.isChecked()&&checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)){
                Ui.toast(this,"Grant location and required permissions, then start live sharing.");if(launch!=null)launchMaps(launch);else requestPermissionsForRole(false);return;
            }
            startSharing(false);
        }
        pendingMapsUri=launch;
        new android.app.AlertDialog.Builder(this).setTitle("Share Google Maps only")
            .setMessage("In the Android chooser select A single app, then Google Maps. Never select Entire screen. If single-app capture is unavailable, cancel and use Eco. Android does not report the selected app to GLACIER.")
            .setPositiveButton("Open Android chooser",(dialog,which)->{
                try{startActivityForResult(getSystemService(android.media.projection.MediaProjectionManager.class).createScreenCaptureIntent(),MIRROR_REQUEST);}
                catch(RuntimeException e){pendingMapsUri=null;selectMode(false);Ui.toast(this,"App capture unavailable; Eco mode selected.");launchMaps(launch);}
            }).setNegativeButton("Use Eco",(dialog,which)->{pendingMapsUri=null;startEco(launch);})
            .setOnCancelListener(dialog->{pendingMapsUri=null;selectMode(false);}).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=MIRROR_REQUEST)return;
        String launch=pendingMapsUri;pendingMapsUri=null;
        if(result==RESULT_OK&&data!=null&&admin&&mirrorPreferred){
            try{startForegroundService(new Intent(this,MirrorService.class).putExtra("result",result).putExtra("consent",data));
                // Launch only after foreground projection initialization has been requested.
                if(launch!=null)h.postDelayed(()->{if(!isFinishing()&&!isDestroyed())launchMaps(launch);},350);
            }catch(RuntimeException e){Ui.toast(this,"Could not start mirroring");launchMaps(launch);}
        }else{selectMode(false);Ui.toast(this,"Screen sharing not granted · Eco mode");launchMaps(launch);}
    }
    private void chooseDestination(){
        if(!admin)return;
        new android.app.AlertDialog.Builder(this).setTitle("Set destination")
            .setItems(new String[]{"Google Maps app · share location","Search place or address","In-app map · pick a point","Enter coordinates / Maps link"},(dialog,which)->{
                if(which==0)openGoogleMapsForDestination();
                else if(which==1)searchDestination();
                else if(which==2)openMapPicker();
                else coordinateEntry();
            }).setNegativeButton("Cancel",null).show();
    }
    private void openGoogleMapsForDestination(){
        new android.app.AlertDialog.Builder(this).setTitle("Choose a Google Maps destination")
            .setMessage("Open Google Maps, select a place or drop a pin, then tap Share and choose GLACIER NAV. A location with explicit coordinates starts our own route directly on the dashboard. No Google Cloud key needed.")
            .setPositiveButton("Open Google Maps",(d,w)->launchMaps("geo:0,0")).setNegativeButton("Cancel",null).show();
    }
    private void confirmDestination(double lat,double lon,String name){
        if(!DestinationInput.valid(lat,lon)){Ui.toast(this,"Invalid destination");return;}
        new android.app.AlertDialog.Builder(this).setTitle("Start GLACIER navigation")
            .setMessage(name+"\n"+String.format(Locale.US,"%.6f, %.6f",lat,lon)+"\n\nGLACIER calculates an independent road route and sends directions directly to the dashboard. Internet and accurate GPS are needed for new routes. Car-profile routing; follow local motorcycle restrictions.")
            .setPositiveButton("Start directions",(dialog,which)->beginDestination(lat,lon)).setNegativeButton("Cancel",null).show();
    }
    private void beginDestination(double lat,double lon){
        if(!admin||!DestinationInput.valid(lat,lon))return;
        if(PhoneService.demoSharing){Ui.toast(this,"Stop demo sharing, then select your destination.");return;}
        selectMode(false);
        setTarget(lat,lon,getPreferences(0).getString("route_endpoint",RouteEngine.DEMO_ENDPOINT),false);
        PhoneService.navigationPulse.signal();
        if(!PhoneService.sharing)startSharing(false);
        Ui.toast(this,"Destination set. GLACIER calculates directions when sharing and GPS are ready.");updateStatus();
    }
    private void coordinateEntry(){
        EditText input=new EditText(this);input.setSingleLine(false);input.setHint("Paste Google Maps share link or latitude, longitude");
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Import destination").setView(input)
            .setPositiveButton("Start directions",null).setNeutralButton("Paste",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(x->{
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
                if(clip!=null&&clip.getItemCount()>0){CharSequence text=clip.getItemAt(0).coerceToText(this);if(text!=null)input.setText(text);}
            });
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                String value=input.getText().toString().trim();if(value.isEmpty()){input.setError("Enter a link or coordinates");return;}
                dialog.dismiss();resolveDestination(value);
            });
        });dialog.show();
    }
    private void searchDestination(){searchDestination("");}
    @SuppressWarnings("deprecation") private void searchDestination(String initial){
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("Place, landmark, city or address");query.setText(initial);
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Search destination").setView(query)
            .setMessage("Search uses Android's geocoding service when available. Confirm the correct result before riding.")
            .setPositiveButton("Search",null).setNeutralButton("Map",(x,y)->openMapPicker()).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(shown->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String q=query.getText().toString().trim();if(q.length()<3||q.length()>160){query.setError("Enter 3–160 characters");return;}
            dialog.dismiss();int generation=++shareGeneration;Ui.toast(this,"Searching for destination…");
            new Thread(()->{
                java.util.ArrayList<android.location.Address> matches=new java.util.ArrayList<>();
                try{if(android.location.Geocoder.isPresent()){java.util.List<android.location.Address> found=new android.location.Geocoder(this,Locale.getDefault()).getFromLocationName(q,6);
                    if(found!=null)for(android.location.Address item:found)if(item.hasLatitude()&&item.hasLongitude()&&DestinationInput.valid(item.getLatitude(),item.getLongitude()))matches.add(item);}
                }catch(Exception ignored){}
                h.post(()->{if(isFinishing()||isDestroyed()||!admin||generation!=shareGeneration)return;
                    if(matches.isEmpty()){new android.app.AlertDialog.Builder(this).setTitle("No search results").setMessage("The Android geocoder may be unavailable. Select a point on the built-in map instead.").setPositiveButton("Open map",(x,y)->openMapPicker()).setNegativeButton("Cancel",null).show();return;}
                    String[] names=new String[matches.size()];for(int i=0;i<names.length;i++){android.location.Address item=matches.get(i);String line=item.getAddressLine(0);names[i]=line==null?String.format(Locale.US,"%.6f, %.6f",item.getLatitude(),item.getLongitude()):line;}
                    new android.app.AlertDialog.Builder(this).setTitle("Select the correct result").setItems(names,(x,y)->{android.location.Address item=matches.get(y);confirmDestination(item.getLatitude(),item.getLongitude(),names[y]);}).setNegativeButton("Cancel",null).show();
                });
            },"glacier-place-search").start();
        }));dialog.show();
    }
    private void openMapPicker(){try{org.maplibre.android.MapLibre.getInstance(this);org.maplibre.android.maps.MapView mapView=new org.maplibre.android.maps.MapView(this,org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(this).textureMode(true));mapView.onCreate(null);LinearLayout l=vertical();TextView info=label("Pan / zoom, then tap a destination while parked.",14,MUTED,false);add(l,info,-2,5);l.addView(mapView,new LinearLayout.LayoutParams(-1,dp(380)));android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("OpenStreetMap destination").setView(l).setNegativeButton("Cancel",null).create();dialog.setOnDismissListener(x->{mapView.onPause();mapView.onStop();mapView.onDestroy();});dialog.show();mapView.onStart();mapView.onResume();mapView.getMapAsync(m->{if(!dialog.isShowing())return;m.setStyle(new org.maplibre.android.maps.Style.Builder().fromUri(RideScreen.STYLE_URL));android.location.Location f=PhoneService.recentFix;if(f==null&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)try{f=getSystemService(android.location.LocationManager.class).getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER);}catch(Exception ignored){}org.maplibre.android.geometry.LatLng ll=f==null?new org.maplibre.android.geometry.LatLng(20.5937,78.9629):new org.maplibre.android.geometry.LatLng(f.getLatitude(),f.getLongitude());m.moveCamera(org.maplibre.android.camera.CameraUpdateFactory.newLatLngZoom(ll,f==null?4:13));m.addOnMapClickListener(point->{dialog.dismiss();confirmDestination(point.getLatitude(),point.getLongitude(),"Map pin");return true;});});}catch(RuntimeException e){coordinateEntry();}}
    private void setTarget(double lat,double lon,String endpoint,boolean resume){RouteEngine.target=new RouteEngine.Target(lat,lon,endpoint,resume);RouteEngine.status="Waiting for accurate GPS";getPreferences(0).edit().putString("journey_lat",Double.toString(lat)).putString("journey_lon",Double.toString(lon)).putString("journey_endpoint",endpoint).apply();}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int top,int bottom,int stroke,int radius){GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,bottom});g.setCornerRadius(dp(radius));if(stroke!=0)g.setStroke(dp(1),stroke);return g;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));return t;}
    private void add(LinearLayout l,View v,int height,int margin){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));p.topMargin=dp(margin);l.addView(v,p);}
    private TextView section(LinearLayout l,String text){TextView t=label(text,17,WHITE,true);t.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));t.setPadding(dp(13),dp(9),dp(12),dp(9));t.setBackground(bg(0xff301016,0xff08090b,RED,8));add(l,t,-2,10);return t;}
    private TextView action(String s,Runnable r){TextView t=label(s,15,WHITE,true);t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(12),dp(12),dp(12));t.setMinHeight(dp(50));t.setBackground(bg(0xff292b30,0xff090a0c,0xff8d343b,9));t.setClickable(true);t.setFocusable(true);t.setOnClickListener(v->r.run());return t;}
    private void button(LinearLayout l,String s,Runnable r){add(l,action(s,r),-2,8);}
    private void pairButtons(LinearLayout l,String a,Runnable ar,String b,Runnable br){if(admin){button(l,a,ar);button(l,b,br);return;}LinearLayout row=horizontal();LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.rightMargin=dp(8);row.addView(action(a,ar),p);row.addView(action(b,br),new LinearLayout.LayoutParams(0,-2,1));add(l,row,-2,8);}
    private void header(LinearLayout root){ImageView im=new ImageView(this);im.setImageResource(admin?com.glacier.nav.connect.R.drawable.header_portrait:com.glacier.nav.connect.R.drawable.header_landscape);im.setScaleType(ImageView.ScaleType.FIT_CENTER);im.setAdjustViewBounds(true);im.setMaxHeight(dp(admin?148:80));im.setContentDescription("GLACIER NAV");add(root,im,-2,0);}
    private void switchRole(boolean nextAdmin){if(admin==nextAdmin&&dashboard==null)return;stopReceiver();if(!nextAdmin){stopService(new Intent(this,MirrorService.class));stopService(new Intent(this,PhoneService.class));}admin=nextAdmin;getPreferences(0).edit().putBoolean("admin_mode",admin).apply();showSetup();}
    private void railButton(LinearLayout rail,String text,boolean selected,Runnable click){TextView v=action(text,click);v.setTextSize(12);v.setPadding(dp(4),dp(8),dp(4),dp(8));v.setCompoundDrawablesWithIntrinsicBounds(null,new RailIcon(text.startsWith("Bluetooth")?0:text.startsWith("Phone")?1:2),null,null);v.setCompoundDrawablePadding(dp(4));v.setBackground(bg(selected?0xffba0a19:0xff191b20,selected?0xff4a060e:0xff07080a,selected?0xffff3944:0xff35383c,8));add(rail,v,-2,8);}
    // Portrait control center. All panels stay attached so changing tabs never stops sharing.
    private LinearLayout adminCard(LinearLayout parent,String title,String subtitle){
        LinearLayout card=vertical();card.setPadding(dp(16),dp(14),dp(16),dp(14));
        card.setBackground(bg(0xff181b21,0xff111318,0xff303640,18));add(parent,card,-2,12);
        add(card,label(title,18,WHITE,true),-2,0);
        if(subtitle!=null)add(card,label(subtitle,13,MUTED,false),-2,5);
        return card;
    }
    private Button adminButton(String text,Runnable click,boolean primary){
        Button b=new Button(this);b.setAllCaps(false);b.setText(text);b.setTextSize(15);b.setTextColor(WHITE);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(12),dp(10),dp(12),dp(10));b.setGravity(Gravity.CENTER);
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x30ffffff),bg(primary?0xffdf2136:0xff252a33,primary?0xffb61023:0xff20242c,primary?0xffff5363:0xff424955,12),null));b.setOnClickListener(v->click.run());return b;
    }
    private void adminButton(LinearLayout parent,String text,Runnable click){add(parent,adminButton(text,click,false),-2,8);}
    private void adminTab(int tab){
        adminPage=tab;
        for(int i=0;i<3;i++){boolean selected=i==tab;adminPanels[i].setVisibility(selected?View.VISIBLE:View.GONE);adminTabs[i].setSelected(selected);adminTabs[i].setTextColor(selected?WHITE:MUTED);adminTabs[i].setBackground(bg(selected?0xff50212a:0xff171a20,selected?0xff35151d:0xff171a20,selected?0xffd53648:0,12));}
        adminScroll.scrollTo(0,0);
    }
    private CheckBox adminOption(LinearLayout card,String title,String key,boolean initial,String note){
        CheckBox box=new CheckBox(this);box.setText(title);box.setTextColor(WHITE);box.setTextSize(15);box.setMinHeight(dp(48));box.setButtonTintList(ColorStateList.valueOf(RED));box.setChecked(getPreferences(0).getBoolean(key,initial));
        box.setOnCheckedChangeListener((v,on)->{getPreferences(0).edit().putBoolean(key,on).apply();if(PhoneService.sharing)Ui.toast(this,"Stop and restart sharing to apply this setting.");});add(card,box,-2,5);add(card,label(note,12,MUTED,false),-2,0);return box;
    }
    private void showAdminSetup(){
        LinearLayout root=vertical();root.setBackgroundColor(0xff0b0d11);root.setPadding(dp(16),dp(8),dp(16),dp(8));
        LinearLayout top=horizontal();LinearLayout brand=vertical();top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        TextView wordmark=label("GLACIER",26,WHITE,true);wordmark.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD_ITALIC));wordmark.setLetterSpacing(.07f);add(brand,wordmark,-2,0);add(brand,label("NAV  /  CONTROL CENTER",10,0xffff6472,true),-2,0);
        Button mode=adminButton("NAV mode",()->switchRole(false),false);mode.setCompoundDrawablesWithIntrinsicBounds(new RailIcon(0),null,null,null);mode.setCompoundDrawablePadding(dp(6));top.addView(mode,new LinearLayout.LayoutParams(-2,-2));add(root,top,-2,0);
        adminScroll=new ScrollView(this);adminScroll.setFillViewport(true);adminScroll.setVerticalScrollBarEnabled(false);root.addView(adminScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout stack=vertical();stack.setPadding(0,dp(5),0,dp(16));adminScroll.addView(stack);adminPanels=new LinearLayout[3];adminTabs=new Button[3];
        for(int i=0;i<3;i++){adminPanels[i]=vertical();add(stack,adminPanels[i],-2,0);}
        LinearLayout ride=adminPanels[0],link=adminPanels[1],settings=adminPanels[2];
        add(ride,label("Your ride",28,WHITE,true),-2,7);add(ride,label("Set up while parked. Keep your dashboard in sync.",13,MUTED,false),-2,3);
        LinearLayout session=adminCard(ride,"Dashboard",null);status=label("Stopped",18,MUTED,true);add(session,status,-2,8);
        adminSummary=label("",13,MUTED,false);add(session,adminSummary,-2,5);sharingSwitch=null;
        adminShareAction=adminButton("Start live sharing",()->{long now=SystemClock.elapsedRealtime();if(now-lastShareTap<1000)return;lastShareTap=now;if(PhoneService.sharing){stopService(new Intent(this,MirrorService.class));stopService(new Intent(this,PhoneService.class));}else startSharing(false);},true);add(session,adminShareAction,-2,12);
        adminButton(session,"Connection setup",()->adminTab(1));
        LinearLayout route=adminCard(ride,"GLACIER navigation","Choose your destination in this app. GLACIER calculates directions and sends the route directly to the dashboard. No external Maps alerts or screen capture required.");
        routeLabel=label("",14,WHITE,false);add(route,routeLabel,-2,8);
        add(route,adminButton("Set destination / start directions",this::chooseDestination,true),-2,10);
        adminButton(route,"Paste Google Maps link",this::coordinateEntry);
        ecoModeButton=adminButton("Start / resume live route sharing",()->startEco(null),false);add(route,ecoModeButton,-2,10);
        mirrorModeButton=adminButton("Google Maps only · start mirror",()->requestMirror(null),false);add(route,mirrorModeButton,-2,8);
        add(route,label("No Google Cloud key needed. Share a destination for an independent route, or choose Google Maps live alerts for navigation started in Google Maps.",12,MUTED,false),-2,5);
        adminButton(route,"End GLACIER route / free roam",()->{
            RouteEngine.target=null;RouteEngine.status="No map destination";PhoneService.navigationPulse.signal();if(PhoneService.activeRoads!=null)PhoneService.activeRoads.plan(null);
            getPreferences(0).edit().remove("journey_lat").remove("journey_lon").remove("journey_endpoint").apply();startEco(null);
        });
        adminButton(route,"Use Google Maps directions · live alerts",this::startGoogleAlerts);
        adminButton(route,"Open Google Maps",()->launchMaps("geo:0,0"));
        LinearLayout offline=adminCard(ride,"Saved road area","Keep your downloaded 10 × 10 km area. With nearby roads enabled, journey roads download in batches automatically after route calculation. Wait for ready status before riding. Not an offline routing engine.");
        offlineLabel=label("Start live sharing to manage saved roads",13,MUTED,false);add(offline,offlineLabel,-2,6);
        adminButton(offline,"Download nearby roads",()->{NearbyRoads r=PhoneService.activeRoads;if(r==null){Ui.toast(this,"Enable nearby roads and start live sharing first");return;}new android.app.AlertDialog.Builder(this).setTitle("Save nearby roads?").setMessage("Sends your current GPS area to OpenStreetMap Overpass; up to 8 MiB per manual response. Stored privately; reusable for up to 7 days. Dense areas may exceed limits. Download only while parked.").setPositiveButton("Download",(d,w)->Ui.toast(this,r.downloadArea())).setNegativeButton("Cancel",null).show();});
        adminButton(offline,"Clear local and journey road caches",()->{NearbyRoads r=PhoneService.activeRoads;if(r==null){Ui.toast(this,"Start live sharing first");return;}Ui.toast(this,r.clearArea());});
        LinearLayout ready=adminCard(ride,"Ride readiness",null);adminReady=label("",14,MUTED,false);adminReady.setLineSpacing(dp(5),1f);add(ready,adminReady,-2,7);adminButton(ready,"Manage permissions",()->adminTab(2));
        add(link,label("Connection",28,WHITE,true),-2,7);add(link,label("Connect the bike display. Keep your intercom on this phone.",13,MUTED,false),-2,3);
        LinearLayout connection=adminCard(link,wifi?"Wi-Fi hotspot":"Bluetooth",wifi?"Join this phone's hotspot from the dashboard.":"Pair both phones in Android Bluetooth settings.");
        networkLabel=label("",13,MUTED,false);add(connection,networkLabel,-2,6);adminButton(connection,"Change connection type",this::chooseTransport);
        bluetoothStatus=label("Bluetooth",14,WHITE,true);add(connection,bluetoothStatus,-2,8);bluetoothStatus.setVisibility(wifi?View.GONE:View.VISIBLE);
        picker=new Spinner(this);picker.setBackground(bg(0xff252a33,0xff20242c,0xff424955,12));picker.setPadding(dp(10),dp(6),dp(10),dp(8));add(connection,picker,56,8);picker.setVisibility(wifi?View.GONE:View.VISIBLE);
        picker.setContentDescription("Paired dashboard phone");picker.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(position>=0&&position<devices.size())getPreferences(0).edit().putString(peerKey(),devices.get(position).getAddress()).apply();}});
        if(wifi)adminButton(connection,"Private Wi-Fi key",this::wifiSettings);else{adminButton(connection,"Pair phones",()->Ui.settings(this));adminButton(connection,"Refresh paired devices",this::refresh);}
        LinearLayout test=adminCard(link,"Connection test","Send simulated navigation to the other phone. Never use demo mode while riding.");adminButton(test,"Start demo sharing",()->startSharing(true));
        add(settings,label("Settings",28,WHITE,true),-2,7);add(settings,label("Permissions, privacy and navigation options.",13,MUTED,false),-2,3);
        LinearLayout permissions=adminCard(settings,"Permissions","Allow access on the primary phone for live ride data.");adminButton(permissions,"Grant required permissions",()->requestPermissionsForRole(false));adminButton(permissions,"Notification access",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));adminButton(permissions,"Android app settings",()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))));
        LinearLayout options=adminCard(settings,"Ride preferences",null);
        adminOption(options,"Show nearby roads","nearby_roads",true,"Sends a small local GPS area to OpenStreetMap Overpass. Restart sharing to apply.");
        caller=adminOption(options,"Share caller name and call timer","share_caller",true,"Call state is displayed with Phone permission. Enable this for caller identity and connected timer. Restart sharing to apply.");
        LinearLayout details=adminCard(settings,"Diagnostics","Connection and notification details stay on this phone.");diagnostics=label("",12,MUTED,false);diagnostics.setTextIsSelectable(true);add(details,diagnostics,-2,8);adminButton(details,"More settings & about",this::showSettings);
        LinearLayout bar=horizontal();bar.setBackground(bg(0xff171a20,0xff171a20,0xff303640,16));bar.setPadding(dp(5),dp(5),dp(5),dp(5));String[] names={"Ride","Connect","Settings"};
        for(int i=0;i<3;i++){final int index=i;Button tab=adminButton(names[i],()->adminTab(index),false);tab.setTextSize(13);adminTabs[i]=tab;LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(2);p.rightMargin=dp(2);bar.addView(tab,p);}add(root,bar,-2,4);
        setContentView(root);adminTab(adminPage);refresh();building=false;updateStatus();
    }
    private void updateAdminReadiness(){
        if(!admin||adminReady==null)return;
        boolean fine=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        boolean gps=false;try{gps=getSystemService(android.location.LocationManager.class).isProviderEnabled(android.location.LocationManager.GPS_PROVIDER);}catch(Exception ignored){}
        String fix=PhoneService.sharing?"Waiting for GPS":"Ready to request GPS";if(!fine)fix="Permission needed";else if(!gps)fix="Location switched off";else {android.location.Location l=PhoneService.recentFix;if(RouteEngine.fresh(l))fix="Good fix · ±"+Math.round(l.getAccuracy())+" m";else if(l!=null)fix=l.hasAccuracy()&&l.getAccuracy()>50?"Weak GPS · ±"+Math.round(l.getAccuracy())+" m (need ≤50 m)":"GPS fix stale · move outdoors";else if(PhoneService.sharing)fix="No GPS fix yet · move outdoors";}
        String text="Location  ·  "+fix+"\nNotifications  ·  "+(RideNotifications.available?"Ready":"Access needed")+"\nCaller details  ·  "+(caller!=null&&caller.isChecked()?(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED?"Allowed":"Phone permission needed"):"Off");
        if(!text.contentEquals(adminReady.getText()))adminReady.setText(text);
        String conn=wifi?(validWifiKey()?"Wi-Fi · key configured":"Wi-Fi · set private key"):(picker!=null&&picker.getSelectedItemPosition()>=0&&picker.getSelectedItemPosition()<devices.size()?"Bluetooth · dashboard selected":"Bluetooth · choose dashboard");
        if(!conn.contentEquals(adminSummary.getText()))adminSummary.setText(conn);
        String action=PhoneService.sharing?"Stop sharing":"Start live sharing";if(!action.contentEquals(adminShareAction.getText()))adminShareAction.setText(action);
        picker.setEnabled(!PhoneService.sharing);
    }
    private void showSetup(){building=true;stopReceiver();setRequestedOrientation(admin?ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().getDecorView().setSystemUiVisibility(0);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
        if(admin){showAdminSetup();return;}
        adminReady=null;adminSummary=null;adminShareAction=null;
        LinearLayout root=vertical();root.setBackgroundColor(0xff050608);root.setPadding(dp(8),dp(3),dp(8),dp(8));header(root);
        LinearLayout body=horizontal();body.setGravity(Gravity.TOP);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout rail=vertical();rail.setPadding(0,dp(4),dp(5),0);body.addView(rail,new LinearLayout.LayoutParams(dp(76),-2));
        railButton(rail,"Bluetooth\nNAV",!admin,()->switchRole(false));railButton(rail,"Phone\nADMIN",admin,()->switchRole(true));railButton(rail,"Settings",false,this::showSettings);
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);body.addView(sc,new LinearLayout.LayoutParams(0,-1,1));LinearLayout content=vertical();content.setPadding(dp(4),0,dp(4),dp(8));sc.addView(content);setContentView(root);
        section(content,admin?"PHONE MANAGEMENT  /  ADMIN":"PHONE PAIRING  /  NAV");
        networkLabel=label("",13,MUTED,false);add(content,networkLabel,-2,4);
        button(content,wifi?"CONNECTION: WI-FI  /  CHANGE":"CONNECTION: BLUETOOTH  /  CHANGE",this::chooseTransport);
        if(wifi)button(content,"WI-FI LINK SETTINGS / SECRET KEY",this::wifiSettings);
        button(content,getPreferences(0).getBoolean("full_map",true)?"MAP: FULL / AUTO FALLBACK":"MAP: LIGHTWEIGHT VECTOR",()->new android.app.AlertDialog.Builder(this).setTitle("Dashboard map detail").setSingleChoiceItems(new String[]{"Full map (hotspot internet needed)","Lightweight vector (no dashboard internet)"},getPreferences(0).getBoolean("full_map",true)?0:1,(d,i)->{getPreferences(0).edit().putBoolean("full_map",i==0).apply();d.dismiss();showSetup();}).setNegativeButton("Cancel",null).show());
        picker=new Spinner(this);picker.setBackground(bg(0xff22242a,0xff101115,0xff777a80,9));picker.setPadding(dp(8),dp(6),dp(8),dp(6));add(content,picker,56,9);
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> p){} public void onItemSelected(android.widget.AdapterView<?> p,View v,int position,long id){if(position>=0&&position<devices.size())getPreferences(0).edit().putString(peerKey(),devices.get(position).getAddress()).apply();}});
        status=label("Not connected",14,MUTED,true);status.setPadding(dp(8),dp(7),dp(8),dp(7));add(content,status,-2,3);
        bluetoothStatus=label("Bluetooth",14,WHITE,true);bluetoothStatus.setGravity(Gravity.CENTER_VERTICAL);bluetoothStatus.setPadding(dp(12),dp(12),dp(12),dp(12));bluetoothStatus.setBackground(bg(0xff172333,0xff090c11,0xff247ed0,8));bluetoothStatus.setOnClickListener(v->Ui.settings(this));add(content,bluetoothStatus,-2,6);
        sharingSwitch=null;
        pairButtons(content,"BLUETOOTH SETTINGS / PAIR PHONES",()->Ui.settings(this),"GRANT BLUETOOTH PERMISSION",()->requestPermissionsForRole(false));
        button(content,"REFRESH PAIRED DEVICES",this::refresh);
        caller=null;diagnostics=null;routeLabel=null;pairButtons(content,"START DASHBOARD",()->startDashboard(false),"PREVIEW DASHBOARD",()->startDashboard(true));TextView note=label(wifi?"Join the primary phone hotspot, enter the same secret key, then start dashboard. Back returns to setup while parked.":"Choose your primary phone. Press Android Back while parked to return to setup.",12,MUTED,false);add(content,note,-2,8);
        refresh();building=false;updateStatus();
    }
    private void showSettings(){new android.app.AlertDialog.Builder(this).setTitle("GLACIER NAV · Settings").setItems(new String[]{"Bluetooth settings","Notification access (Admin)","App permissions","About this prototype"},(d,w)->{if(w==0)Ui.settings(this);else if(w==1)startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));else if(w==2)startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));else new android.app.AlertDialog.Builder(this).setTitle("GLACIER NAV V0.6.6").setMessage("One app, two roles. Android 10+. In-app destination selection and independent route sync over Wi-Fi or Bluetooth; optional Google Maps app capture over private Wi-Fi, GPS speed, music and incoming-call duration. Clock: 12-hour. Use the helmet intercom for audio and call controls. Configure only while parked.").setPositiveButton("OK",null).show();}).setNegativeButton("Close",null).show();}
    private String peerKey(){return admin?"admin_peer":"nav_peer";}
    private void refresh(){if(picker!=null&&dashboard==null)devices=Ui.paired(this,picker,getPreferences(0).getString(peerKey(),""));}
    private void updateStatus(){if(dashboard!=null||status==null||building)return;boolean connected=admin&&PhoneService.sharing&&PhoneService.status.equals("Dashboard connected");status.setText(admin?PhoneService.status:"Ready to receive · start dashboard");status.setTextColor(connected?GREEN:MUTED);try{BluetoothAdapter a=Ui.adapter(this);boolean on=Ui.btAllowed(this)&&a!=null&&a.isEnabled();bluetoothStatus.setText("BLUETOOTH     "+(on?"● ON":"○ OFF / PERMISSION NEEDED")+"   ›");bluetoothStatus.setTextColor(on?GREEN:WHITE);}catch(Exception ignored){bluetoothStatus.setText("BLUETOOTH · open settings");}if(sharingSwitch!=null){updatingSwitch=true;sharingSwitch.setChecked(PhoneService.sharing);updatingSwitch=false;}if(networkLabel!=null)networkLabel.setText(wifi?(admin?"Wi-Fi hotspot · port "+WifiLink.PORT+" · address shown after starting sharing":"Wi-Fi host: "+getPreferences(0).getString("wifi_host","Auto (hotspot gateway)")):"Bluetooth moving route · select paired phone");updateModeLabel();if(offlineLabel!=null){NearbyRoads r=PhoneService.activeRoads;offlineLabel.setText(r==null?"Start live sharing to manage saved roads":r.offlineStatus+"\n"+r.corridorStatus+"\n"+RouteEngine.archiveStatus);}if(diagnostics!=null)diagnostics.setText("Notification access: "+(RideNotifications.available?"active":"NOT CONNECTED · open Notification access and enable GLACIER NAV")+"\nMusic: "+PhoneService.mediaDiagnostic+"\nCalls: "+PhoneService.callDiagnostic+"\nMaps diagnostics (local only):\n"+RideNotifications.mapsDiagnostic);updateAdminReadiness();}
    private void requestPermissionsForRole(boolean demoOnly){ArrayList<String> list=new ArrayList<>();if(!wifi&&Build.VERSION.SDK_INT>=31&&!Ui.btAllowed(this))list.add(Manifest.permission.BLUETOOTH_CONNECT);if(admin&&!demoOnly){if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){list.add(Manifest.permission.ACCESS_COARSE_LOCATION);list.add(Manifest.permission.ACCESS_FINE_LOCATION);}if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)list.add(Manifest.permission.READ_PHONE_STATE);}if(admin&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)list.add(Manifest.permission.POST_NOTIFICATIONS);if(list.isEmpty()){refresh();Ui.toast(this,"Required permissions already granted.");}else requestPermissions(list.toArray(new String[0]),5);}
    private String selectedPeer(){if(!Ui.btAllowed(this)){requestPermissionsForRole(false);return null;}int i=picker==null?-1:picker.getSelectedItemPosition();if(i<0||i>=devices.size()){refresh();Ui.toast(this,"Pair and select the other phone first (not your intercom).");return null;}String peer=devices.get(i).getAddress();getPreferences(0).edit().putString(peerKey(),peer).apply();return peer;}
    private void startSharing(boolean demoOnly){if(PhoneService.sharing){Ui.toast(this,"Sharing is already running. Stop it before changing settings.");return;}if((!wifi&&!Ui.btAllowed(this))||(!demoOnly&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)){pendingLivePermission=!demoOnly;requestPermissionsForRole(demoOnly);Ui.toast(this,"Grant permissions, then start sharing again.");return;}String peer=wifi?"":selectedPeer();if(peer==null)return;if(wifi&&!validWifiKey()){wifiSettings();return;}if(!demoOnly&&!RideNotifications.available)Ui.toast(this,"Enable notification access for Google Maps instructions, music and call information");if(!demoOnly&&!getSystemService(android.location.LocationManager.class).isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)){Ui.toast(this,"Enable phone location first.");return;}boolean share=caller!=null&&caller.isChecked();if(share&&!demoOnly&&checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED){pendingLivePermission=true;requestPermissionsForRole(false);Ui.toast(this,"Grant Phone permission for call timing, then start again.");return;}try{startForegroundService(new Intent(this,PhoneService.class).putExtra("peer",peer).putExtra("demo",demoOnly).putExtra("caller",share).putExtra("nearbyRoads",getPreferences(0).getBoolean("nearby_roads",true)).putExtra("wifi",wifi).putExtra("wifiKey",getPreferences(0).getString("wifi_key","")));if(!demoOnly)getPreferences(0).edit().putBoolean("live_setup_done",true).putBoolean("live_wifi",wifi).putString("live_peer",peer).apply();}catch(Exception e){Ui.toast(this,"Unable to start: "+e.getMessage());}}
    private void startDashboard(boolean local){String peer=local||wifi?"":selectedPeer();if(peer==null)return;if(wifi&&!local&&!validWifiKey()){wifiSettings();return;}stopService(new Intent(this,PhoneService.class));stopReceiver();demo=local;rideScreen=new RideScreen(this,!local&&getPreferences(0).getBoolean("full_map",true));dashboard=rideScreen.dash;setContentView(rideScreen);rideScreen.start();rideScreen.resume();getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);immersive();if(local)h.post(localDemo);else if(wifi){wifiReceiver=new WifiReceiver(getPreferences(0).getString("wifi_host",""),getPreferences(0).getString("wifi_key",""));wifiReceiver.start();}else{receiver=new Receiver(peer);receiver.start();}}
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);}
    @Override public void onWindowFocusChanged(boolean f){super.onWindowFocusChanged(f);if(f&&dashboard!=null)immersive();}
    @Override protected void onResume(){super.onResume();visible=true;if(admin&&!RideNotifications.available){try{android.app.NotificationManager nm=getSystemService(android.app.NotificationManager.class);android.content.ComponentName component=new android.content.ComponentName(this,RideNotifications.class);if(nm.isNotificationListenerAccessGranted(component))android.service.notification.NotificationListenerService.requestRebind(component);}catch(RuntimeException ignored){}}if(dashboard==null)refresh();else if(rideScreen!=null){rideScreen.start();rideScreen.resume();}h.removeCallbacks(tick);h.post(tick);}
    @Override protected void onPause(){visible=false;h.removeCallbacks(tick);if(rideScreen!=null)rideScreen.pause();super.onPause();}
    @Override protected void onStop(){if(rideScreen!=null)rideScreen.stop();super.onStop();}
    @Override public void onLowMemory(){super.onLowMemory();if(rideScreen!=null)rideScreen.lowMemory();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(dashboard==null)refresh();
        if(r==5&&pendingLivePermission){pendingLivePermission=false;
            boolean core=(wifi||Ui.btAllowed(this))&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
            boolean callReady=caller==null||!caller.isChecked()||checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED;
            if(admin&&core&&callReady&&!PhoneService.sharing)h.post(()->startSharing(false));
            else Ui.toast(this,"Grant the missing permissions in Settings and start sharing.");
        }
    }
    @Override public void onBackPressed(){if(dashboard!=null)showSetup();else if(admin&&adminPage!=0)adminTab(0);else super.onBackPressed();}
    private void stopReceiver(){demo=false;h.removeCallbacks(localDemo);if(receiver!=null){receiver.end();receiver=null;}if(wifiReceiver!=null){wifiReceiver.end();wifiReceiver=null;}if(rideScreen!=null){rideScreen.dispose();rideScreen=null;}dashboard=null;}
    @Override protected void onDestroy(){h.removeCallbacks(tick);stopReceiver();super.onDestroy();}
    private void chooseTransport(){if(PhoneService.sharing){Ui.toast(this,"Stop sharing first.");return;}new android.app.AlertDialog.Builder(this).setTitle("Dashboard connection").setSingleChoiceItems(new String[]{"Wi-Fi (optional Google Maps mirror)","Classic Bluetooth (recommended · navigation and media)"},wifi?0:1,(d,i)->{wifi=i==0;getPreferences(0).edit().putBoolean("wifi_mode",wifi).apply();d.dismiss();showSetup();}).setNegativeButton("Cancel",null).show();}
    private boolean validWifiKey(){return getPreferences(0).getString("wifi_key","").matches("[0-9a-fA-F]{32}");}
    private void wifiSettings(){if(PhoneService.sharing){Ui.toast(this,"Stop sharing before changing Wi-Fi settings.");return;}LinearLayout l=vertical();l.setPadding(dp(18),dp(8),dp(18),dp(8));TextView note=label(admin?"Turn on your Samsung mobile hotspot. Generate a private key and copy it to the bike phone. Do not post the key publicly.":"Join the Samsung hotspot. Enter its private key. Leave address blank for the hotspot gateway, or enter the address shown in Admin.",14,MUTED,false);add(l,note,-2,5);EditText key=new EditText(this);key.setSingleLine(true);key.setText(getPreferences(0).getString("wifi_key",""));key.setHint("32-character secret key");add(l,key,-2,6);if(admin)button(l,"GENERATE RANDOM KEY",()->key.setText(WifiLink.newKey()));EditText host=new EditText(this);host.setSingleLine(true);host.setHint("Admin IPv4 address (optional)");host.setText(getPreferences(0).getString("wifi_host",""));if(!admin)add(l,host,-2,6);android.app.AlertDialog dlg=new android.app.AlertDialog.Builder(this).setTitle("Private Wi-Fi link").setView(l).setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();dlg.setOnShowListener(x->dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String k=key.getText().toString().trim(),a=host.getText().toString().trim();if(!k.matches("[0-9a-fA-F]{32}")){key.setError("Use exactly 32 hex characters");return;}if(!admin&&!a.isEmpty()&&!isPrivateHost(a)){host.setError("Enter local private IPv4 address");return;}getPreferences(0).edit().putString("wifi_key",k).putString("wifi_host",a).apply();dlg.dismiss();updateStatus();}));dlg.show();}
    static boolean isPrivateHost(String a){if(!a.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))return false;try{InetAddress ip=InetAddress.getByName(a);return ip instanceof Inet4Address&&ip.isSiteLocalAddress();}catch(Exception e){return false;}}
    private Network wifiNetwork(){ConnectivityManager cm=getSystemService(ConnectivityManager.class);for(Network n:cm.getAllNetworks()){NetworkCapabilities c=cm.getNetworkCapabilities(n);if(c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return n;}throw new IllegalStateException("Join hotspot first");}
    private String wifiGateway(Network n){ConnectivityManager cm=getSystemService(ConnectivityManager.class);LinkProperties l=cm.getLinkProperties(n);if(l!=null)for(RouteInfo r:l.getRoutes()){InetAddress g=r.getGateway();if(r.isDefaultRoute()&&g instanceof Inet4Address&&g.isSiteLocalAddress())return g.getHostAddress();}throw new IllegalStateException("Enter Admin IP manually");}
    final class WifiReceiver extends Thread {final String host,key;volatile boolean running=true;volatile Socket socket;WifiReceiver(String host,String key){super("glacier-wifi-dash");this.host=host;this.key=key;}void message(String s){h.post(()->{if(wifiReceiver==this&&rideScreen!=null)rideScreen.waiting(s);});}void data(JSONObject j){h.post(()->{if(wifiReceiver==this&&rideScreen!=null)rideScreen.frame(j);});}@Override public void run(){while(running){try(Socket s=new Socket()){socket=s;if(!running)break;Network network=wifiNetwork();network.bindSocket(s);String address=host.isEmpty()?wifiGateway(network):host;if(!isPrivateHost(address))throw new IOException("Not a private IPv4 host");message("Connecting Wi-Fi · "+address);s.connect(new InetSocketAddress(address,WifiLink.PORT),5000);try(WifiLink link=new WifiLink(s,key,false)){while(running){byte[] packet=link.read();if(packet.length>1&&packet[0]==77){android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeByteArray(packet,1,packet.length-1);if(b!=null){h.post(()->{if(wifiReceiver==this&&rideScreen!=null)rideScreen.mirror(b);else b.recycle();});}continue;}JSONObject j=new JSONObject(new String(packet,StandardCharsets.UTF_8));if(j.optInt("v")!=1)throw new IOException("Protocol mismatch");data(j);}}}catch(Exception e){if(running)message("Wi-Fi disconnected · check hotspot / key");}finally{socket=null;}if(running)try{Thread.sleep(2000);}catch(InterruptedException ignored){}}}void end(){running=false;Socket s=socket;if(s!=null)try{s.close();}catch(IOException ignored){}interrupt();}}
    final class RailIcon extends android.graphics.drawable.Drawable {
        final int kind; final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        RailIcon(int k){kind=k;setBounds(0,0,dp(24),dp(24));}
        @Override public int getIntrinsicWidth(){return dp(24);}
        @Override public int getIntrinsicHeight(){return dp(24);}
        @Override public void draw(android.graphics.Canvas c){android.graphics.Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);paint.setColor(WHITE);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);android.graphics.Path p=new android.graphics.Path();if(kind==0){p.moveTo(12,2);p.lineTo(18,8);p.lineTo(6,18);p.moveTo(12,2);p.lineTo(12,22);p.lineTo(18,16);p.lineTo(6,6);c.drawPath(p,paint);}else if(kind==1){c.drawRoundRect(6,2,18,22,2,2,paint);c.drawLine(10,5,14,5,paint);c.drawLine(11,19,13,19,paint);}else{c.drawCircle(12,12,6,paint);c.drawCircle(12,12,2,paint);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,3,12,6,paint);c.restore();}}c.restore();}
        @Override public void setAlpha(int a){paint.setAlpha(a);}
        @Override public void setColorFilter(android.graphics.ColorFilter f){paint.setColorFilter(f);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    final class Receiver extends Thread {
        final String peer;volatile boolean running=true;volatile BluetoothServerSocket server;volatile BluetoothSocket client;
        Receiver(String p){super("glacier-dash");peer=p;}
        void message(String s){h.post(()->{if(receiver==this&&rideScreen!=null)rideScreen.waiting(s);});}
        void data(JSONObject j){h.post(()->{if(receiver==this&&rideScreen!=null)rideScreen.frame(j);});}
        @Override public void run(){while(running){try{BluetoothAdapter a=Ui.adapter(ConnectActivity.this);if(a==null||!a.isEnabled())throw new IOException("Enable Bluetooth");server=a.listenUsingRfcommWithServiceRecord("GLACIER DASH",Protocol.UUID_SERVICE);if(!running)break;message("Waiting for primary phone");while(running){client=server.accept();if(!running)break;if(!peer.equals(client.getRemoteDevice().getAddress())||client.getRemoteDevice().getBondState()!=BluetoothDevice.BOND_BONDED){closeClient();continue;}try{DataInputStream in=new DataInputStream(client.getInputStream());while(running)data(Protocol.read(in));}catch(Exception e){if(running)message("Disconnected — waiting to reconnect");}finally{closeClient();}}}catch(Exception e){if(running)message("Bluetooth unavailable — retrying");}finally{closeClient();closeServer();}if(running)try{Thread.sleep(2000);}catch(InterruptedException ignored){}}}
        void closeClient(){BluetoothSocket c=client;client=null;if(c!=null)try{c.close();}catch(IOException ignored){}}
        void closeServer(){BluetoothServerSocket s=server;server=null;if(s!=null)try{s.close();}catch(IOException ignored){}}
        void end(){running=false;closeClient();closeServer();interrupt();}
    }
}
