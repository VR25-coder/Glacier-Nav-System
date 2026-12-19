package com.glacier.nav;
import android.app.*;import android.bluetooth.*;import android.content.*;import android.content.pm.ServiceInfo;import android.location.*;import android.media.MediaMetadata;import android.media.session.*;import android.os.*;import org.json.JSONObject;import java.io.*;import java.util.*;import java.net.*;import java.nio.charset.StandardCharsets;import org.json.JSONArray;
@SuppressWarnings("MissingPermission")
public class PhoneService extends Service implements LocationListener {
 static volatile String status="Stopped";static volatile boolean sharing=false;static volatile boolean demoSharing=false;volatile boolean running;volatile BluetoothSocket socket;Thread worker;volatile BleLink.Client bleClient; boolean ble;LocationManager lm;volatile int speed=-1;volatile long lastFix;boolean demo,shareCaller;String peer; boolean wifi; String wifiKey; volatile ServerSocket wifiServer; volatile Socket wifiClient; RouteEngine routeEngine; NearbyRoads nearbyRoads; static volatile Location recentFix; static volatile NearbyRoads activeRoads;
 static final LivePulse navigationPulse=new LivePulse();
 @Override public IBinder onBind(Intent i){return null;}
 @Override public int onStartCommand(Intent i,int flags,int id){if(running){status="Already running — Stop before changing settings";return START_NOT_STICKY;}if(i==null){stopSelf();return START_NOT_STICKY;}peer=i.getStringExtra("peer");demo=i.getBooleanExtra("demo",false);shareCaller=i.getBooleanExtra("caller",false);wifi=i.getBooleanExtra("wifi",false);ble=i.getBooleanExtra("ble",false);wifiKey=i.getStringExtra("wifiKey");
  try{NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("ride","Glacier ride",NotificationManager.IMPORTANCE_LOW));PendingIntent pi=PendingIntent.getActivity(this,0,new Intent(this,ConnectActivity.class),PendingIntent.FLAG_IMMUTABLE);startForeground(1,new Notification.Builder(this,"ride").setContentTitle("GLACIER NAV • Admin").setContentText(demo?"Demo sharing active":"Live dashboard sharing active").setSmallIcon(android.R.drawable.ic_dialog_map).setContentIntent(pi).build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE|(demo?0:ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION));
   if(!demo){routeEngine=new RouteEngine(this,true);if(i.getBooleanExtra("nearbyRoads",true)){nearbyRoads=new NearbyRoads(this);activeRoads=nearbyRoads;routeEngine.onRoute=nearbyRoads::plan;}lm=getSystemService(LocationManager.class);lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000,0,this,Looper.getMainLooper());Location cached=lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);if(RouteEngine.fresh(cached))onLocationChanged(cached);}
  }catch(Exception e){status="Start failed: "+e.getClass().getSimpleName();stopSelf();return START_NOT_STICKY;}
  running=true;demoSharing=demo;sharing=true;worker=new Thread(wifi?this::wifiLoop:ble?this::bleLoop:this::loop,"glacier-connect");worker.start();return START_NOT_STICKY;
 }
 @Override public void onLocationChanged(Location l){recentFix=new Location(l);if(routeEngine!=null)routeEngine.location(l);if(nearbyRoads!=null)nearbyRoads.location(l);if(l.hasSpeed()&&l.hasAccuracy()&&l.getAccuracy()<=35&&(!l.hasSpeedAccuracy()||l.getSpeedAccuracyMetersPerSecond()<=3)){speed=Math.max(0,Math.round(l.getSpeed()*3.6f));lastFix=l.getElapsedRealtimeNanos()/1000000L;}else{speed=-1;lastFix=0;}navigationPulse.signal();}
 void loop(){while(running){BluetoothSocket local=null;try{BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();if(a==null||!a.isEnabled())throw new IOException("Enable Bluetooth");BluetoothDevice d=a.getRemoteDevice(peer);if(d.getBondState()!=BluetoothDevice.BOND_BONDED)throw new IOException("Pair dashboard first");status="Connecting to selected dashboard";local=d.createRfcommSocketToServiceRecord(Protocol.UUID_SERVICE);socket=local;if(!running)break;local.connect();DataOutputStream out=new DataOutputStream(local.getOutputStream());status="Dashboard connected";while(running){long seen=navigationPulse.version();Protocol.send(out,demo?VectorFrames.demo(SystemClock.elapsedRealtime()):live(true));if(demo)Thread.sleep(1000);else navigationPulse.await(seen,1000);}}
   catch(Exception e){if(running)status="Waiting / retrying: "+e.getClass().getSimpleName();}finally{close(local);if(socket==local)socket=null;}if(running)try{Thread.sleep(2000);}catch(InterruptedException ignored){} }
 }
 void bleLoop(){
  while(running){try(BleLink.Client client=new BleLink.Client()){
   bleClient=client;if(!running)break;
   BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();if(a==null||!a.isEnabled())throw new IOException("Enable Bluetooth");
   BluetoothDevice peerDevice=a.getRemoteDevice(peer);if(peerDevice.getBondState()!=BluetoothDevice.BOND_BONDED)throw new IOException("Pair dashboard first");
   status="Connecting priority BLE";client.connect(this,peerDevice);status="Dashboard connected";
   PriorityPackets queue=new PriorityPackets();String[] sent=new String[PriorityPackets.CHANNELS];long routeAt=-5000,roadsAt=-5000,seen=-1,next=0;
   while(running){
    long now=SystemClock.elapsedRealtime(),version=navigationPulse.version();
    if(now>=next||(!demo&&version!=seen)){
     seen=version;next=now+1000;JSONObject frame=demo?VectorFrames.demo(now):live(true);
     for(int c=0;c<PriorityPackets.CHANNELS;c++){
      JSONObject part=BleFrames.section(frame,c);String signature=part.toString();
      if(c==PriorityPackets.CALL){JSONObject key=new JSONObject(signature);key.remove("callSeconds");signature=key.toString();}
      if(c==PriorityPackets.NAV){queue.offer(c,BleFrames.bytes(part));continue;}
      boolean changed=!signature.equals(sent[c]);
      if(c==PriorityPackets.ROUTE&&sent[c]!=null&&now-routeAt<2000&&!part.optString("routeId").equals(new JSONObject(sent[c]).optString("routeId")))routeAt=-5000;
      if(changed&&(c!=PriorityPackets.ROUTE||now-routeAt>=2000)&&(c!=PriorityPackets.ROADS||now-roadsAt>=4000)){
       queue.offer(c,BleFrames.bytes(part));sent[c]=signature;if(c==PriorityPackets.ROUTE)routeAt=now;if(c==PriorityPackets.ROADS)roadsAt=now;
      }
     }
    }
    byte[] packet=queue.next(client.mtu());if(packet!=null)client.write(packet);
    else navigationPulse.await(seen,Math.max(1,next-SystemClock.elapsedRealtime()));
   }
  }catch(Exception e){if(running)status="BLE retrying · "+e.getClass().getSimpleName();}
  finally{bleClient=null;}if(running)try{Thread.sleep(1500);}catch(InterruptedException ignored){}
  }
 }
 void wifiLoop(){
  while(running){try(ServerSocket listener=new ServerSocket()){
   wifiServer=listener;listener.setReuseAddress(true);listener.bind(new InetSocketAddress(WifiLink.PORT));status="Wi-Fi ready · "+localAddresses();
   while(running){try(Socket client=listener.accept()){wifiClient=client;if(!running)break;
    try(WifiLink link=new WifiLink(client,wifiKey,true)){
     status="Dashboard connected";MirrorService.connected=!demo;long nextTelemetry=0,seen=-1;byte[] last=null;
     while(running){long now=SystemClock.elapsedRealtime();
      byte[] frame=demo?null:MirrorService.latest;
      if(NavMode.sendMirror(MirrorService.active,MirrorService.connected,demo,frame!=null)&&frame!=last){link.send(frame);last=frame;}
      long version=navigationPulse.version();if(now>=nextTelemetry||(!demo&&version!=seen)){seen=version;JSONObject j=demo?VectorFrames.demo(now):live(true);j.put("mirrorActive",NavMode.sendMirror(MirrorService.active,MirrorService.connected,demo,MirrorService.latest!=null));link.send(j.toString().getBytes(StandardCharsets.UTF_8));nextTelemetry=now+1000;}
      if(demo)Thread.sleep(500);else navigationPulse.await(seen,MirrorService.active?100:Math.max(1,nextTelemetry-SystemClock.elapsedRealtime()));
     }
    }catch(Exception e){if(running)status="Wi-Fi waiting · "+localAddresses();}
    finally{MirrorService.connected=false;MirrorService.latest=null;}
   }finally{wifiClient=null;}}
  }catch(Exception e){if(running)status="Wi-Fi retrying: "+e.getClass().getSimpleName();}
  finally{wifiServer=null;MirrorService.connected=false;MirrorService.latest=null;}
  if(running)try{Thread.sleep(2000);}catch(InterruptedException ignored){}}
 }
 static String localAddresses(){StringJoiner j=new StringJoiner(" / ");try{Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();while(all.hasMoreElements()){NetworkInterface n=all.nextElement();if(!n.isUp()||n.isLoopback())continue;Enumeration<InetAddress> ips=n.getInetAddresses();while(ips.hasMoreElements()){InetAddress a=ips.nextElement();if(a instanceof Inet4Address&&a.isSiteLocalAddress())j.add(a.getHostAddress());}}}catch(Exception ignored){}return j.length()==0?"check hotspot":j.toString();}
 JSONObject live(boolean withMap){RideNotifications.State n=RideNotifications.state;String[] m=media();int sp=lastFix>0&&SystemClock.elapsedRealtime()-lastFix<=5000?speed:-1;String d=n.direction,dist=n.distance,ins=n.instruction;boolean waiting=n.navWaiting;RouteEngine.Target target=RouteEngine.target;RouteEngine.Snapshot snap=routeEngine==null?null:routeEngine.snapshot;boolean own=withMap&&target!=null&&!MirrorService.active;
  if(own){if(!RouteEngine.fresh(recentFix)){d="UNKNOWN";dist="—";ins="Waiting for accurate GPS";waiting=true;}else if(snap!=null&&snap.target==target){d=snap.direction;dist=snap.distance;ins=snap.instruction;waiting=snap.waiting;}else{d="UNKNOWN";dist="—";ins="Preparing GLACIER route";waiting=true;}}
  JSONObject j=Protocol.withRideState(Protocol.frame(sp,d,dist,ins,m[0],m[1],m[2],shareCaller?n.caller:"",false),waiting,shareCaller?n.callPhase:"IDLE",shareCaller&&n.callStart>=0?Math.max(0,(SystemClock.elapsedRealtime()-n.callStart)/1000):-1);
  if(withMap)try{j.put("routeMode",true);j.put("alertsOnly",!own);j.put("independentRoute",own);j.put("mapsActive",!"NONE".equals(n.direction));j.put("mapsTripSummary",own?"":n.tripSummary);Location l=recentFix;boolean valid=RouteEngine.fresh(l);j.put("gpsValid",valid);if(l==null)j.put("gpsState","No GPS fix yet");else if(!valid)j.put("gpsState",!l.hasAccuracy()?"GPS accuracy unavailable":l.getAccuracy()>50?"GPS accuracy ±"+Math.round(l.getAccuracy())+" m":"GPS fix is stale");if(valid){j.put("gpsAgeMs",Math.max(0,SystemClock.elapsedRealtime()-l.getElapsedRealtimeNanos()/1000000L));j.put("gpsAccuracy",l.getAccuracy());j.put("lat",l.getLatitude());j.put("lon",l.getLongitude());if(l.hasBearing()&&l.hasSpeed()&&l.getSpeed()>1.5&&(!l.hasBearingAccuracy()||l.getBearingAccuracyDegrees()<=35))j.put("bearing",l.getBearing());}if(own&&snap!=null&&snap.target==target){if(snap.route!=null){j.put("routeId",snap.route.id);double ahead=VectorFrames.lookAhead(snap.distance,sp);j.put("ahead",ahead);double along=snap.along;
    if(valid&&!snap.waiting){RouteMath.Match match=RouteMath.nearest(snap.route.points,snap.route.cum,l.getLongitude(),l.getLatitude(),along,true);
      if(SmoothCamera.maySnap(match.off,l.getAccuracy(),false)&&Math.abs(match.along-along)<=80){along=match.along;double[] pos=VectorRoute.point(snap.route.points,snap.route.cum,along);j.put("lat",pos[1]);j.put("lon",pos[0]);j.put("mapMatched",true);
       if(!j.has("bearing")&&l.hasSpeed()&&l.getSpeed()>1.5){double heading=SmoothCamera.routeHeading(snap.route.points,snap.route.cum,along);if(Double.isFinite(heading))j.put("bearing",heading);}
      }}
    j.put("geometry",VectorFrames.geometry(VectorRoute.window(snap.route.points,snap.route.cum,along,ahead+180)));}j.put("remaining",snap.remaining);j.put("etaSeconds",snap.seconds);} if(nearbyRoads!=null){if(valid)nearbyRoads.attach(j,l.getLongitude(),l.getLatitude());else nearbyRoads.attachPreview(j);}else j.put("roadsState","Nearby roads disabled"); }catch(Exception ignored){}return j;}
 String[] media(){try{MediaSessionManager mm=getSystemService(MediaSessionManager.class);List<MediaController> list=mm.getActiveSessions(new ComponentName(this,RideNotifications.class));MediaController best=null;for(MediaController c:list){if(c.getMetadata()==null)continue;if(best==null)best=c;PlaybackState p=c.getPlaybackState();if(p!=null&&p.getState()==PlaybackState.STATE_PLAYING){best=c;break;}}if(best!=null){MediaMetadata md=best.getMetadata();PlaybackState p=best.getPlaybackState();String state=p==null?"UNKNOWN":p.getState()==PlaybackState.STATE_PLAYING?"PLAYING":p.getState()==PlaybackState.STATE_PAUSED?"PAUSED":"STOPPED";if(md!=null&&!state.equals("STOPPED"))return new String[]{md.getString(MediaMetadata.METADATA_KEY_TITLE),md.getString(MediaMetadata.METADATA_KEY_ARTIST),state};}}catch(Exception ignored){}return new String[]{"","","UNKNOWN"};}
 static void close(BluetoothSocket s){if(s!=null)try{s.close();}catch(IOException ignored){}}
 @Override public void onDestroy(){running=false;navigationPulse.signal();sharing=false;demoSharing=false;stopService(new Intent(this,MirrorService.class));close(socket);BleLink.Client bc=bleClient;if(bc!=null)bc.close();try{if(wifiClient!=null)wifiClient.close();}catch(IOException ignored){}try{if(wifiServer!=null)wifiServer.close();}catch(IOException ignored){}if(routeEngine!=null)routeEngine.close();if(nearbyRoads!=null){nearbyRoads.close();if(activeRoads==nearbyRoads)activeRoads=null;}recentFix=null;if(worker!=null)worker.interrupt();if(lm!=null)lm.removeUpdates(this);status="Stopped";super.onDestroy();}
}
