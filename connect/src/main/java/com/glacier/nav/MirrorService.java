package com.glacier.nav;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.os.*;
import java.io.ByteArrayOutputStream;

/** Explicit Android screen-sharing consent, low-resolution Wi-Fi frames, no recording to disk. */
public final class MirrorService extends Service {
    static volatile boolean active, connected;
    static volatile byte[] latest;
    static void stopFrames(){active=false;latest=null;}
    private HandlerThread worker;
    private Handler handler;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private int width,height,density;
    private long lastFrame;
    private volatile boolean contentVisible=true;
    private volatile boolean closing;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&"stop".equals(i.getAction())){stopSelf();return START_NOT_STICKY;}
        if(worker!=null)return START_NOT_STICKY;
        Intent consent=i==null?null:(Intent)i.getParcelableExtra("consent");
        if(consent==null){stopSelf();return START_NOT_STICKY;}
        try{
            NotificationManager nm=getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("mirror","Screen sharing",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,642,new Intent(this,MirrorService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
            startForeground(2,new Notification.Builder(this,"mirror").setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("GLACIER NAV · Screen mirroring").setContentText("Share Google Maps only. Tap Stop to end capture.")
                .addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(i.getIntExtra("result",Activity.RESULT_CANCELED),consent);
            if(projection==null)throw new IllegalStateException("Missing consent");
            worker=new HandlerThread("glacier-mirror");worker.start();handler=new Handler(worker.getLooper());
            android.util.DisplayMetrics dm=getResources().getDisplayMetrics();density=dm.densityDpi;
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onStop(){active=false;latest=null;stopSelf();}
                @Override public void onCapturedContentResize(int w,int h){if(!closing&&display!=null)resize(w,h);}
                @Override public void onCapturedContentVisibilityChanged(boolean visible){contentVisible=visible;if(!visible)latest=null;}
            },handler);
            handler.post(()->{try{
                resize(dm.widthPixels,dm.heightPixels);
                if(!closing)active=true;
            }catch(RuntimeException e){stopSelf();}});
        }catch(RuntimeException e){stopSelf();}
        return START_NOT_STICKY;
    }
    private void resize(int w,int h){
        if(w<1||h<1||closing)return;
        float scale=Math.min(1f,960f/Math.max(w,h));
        int nw=Math.max(2,Math.round(w*scale)),nh=Math.max(2,Math.round(h*scale));
        if(reader!=null&&width==nw&&height==nh)return;
        latest=null;
        ImageReader next=ImageReader.newInstance(nw,nh,PixelFormat.RGBA_8888,2);
        next.setOnImageAvailableListener(this::capture,handler);
        ImageReader previous=reader;
        try{
            if(display==null)display=projection.createVirtualDisplay("GLACIER Maps",nw,nh,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,next.getSurface(),null,handler);
            else{display.resize(nw,nh,density);display.setSurface(next.getSurface());}
            width=nw;height=nh;reader=next;if(previous!=null)previous.close();
        }catch(RuntimeException e){next.close();stopSelf();}
    }
    private void capture(ImageReader source){
        try(Image img=source.acquireLatestImage()){
            if(img==null||source!=reader||closing||!active||!connected||!contentVisible)return;
            long now=SystemClock.elapsedRealtime();if(now-lastFrame<200)return;lastFrame=now;
            Image.Plane plane=img.getPlanes()[0];int stride=plane.getPixelStride(),row=plane.getRowStride();
            int w=img.getWidth(),h=img.getHeight(),padded=row/stride;
            Bitmap raw=Bitmap.createBitmap(padded,h,Bitmap.Config.ARGB_8888);
            Bitmap clean=null;
            try{
                raw.copyPixelsFromBuffer(plane.getBuffer());
                clean=padded==w?raw:Bitmap.createBitmap(raw,0,0,w,h);
                ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(77);
                if(clean.compress(Bitmap.CompressFormat.JPEG,65,out)&&out.size()<WifiLink.MAX-16&&active&&connected&&contentVisible&&!closing)latest=out.toByteArray();
            }finally{if(clean!=null&&clean!=raw)clean.recycle();raw.recycle();}
        }catch(RuntimeException ignored){}
    }
    @Override public void onDestroy(){
        closing=true;active=false;latest=null;
        Runnable release=()->{if(display!=null){display.release();display=null;}if(reader!=null){reader.close();reader=null;}if(projection!=null){projection.stop();projection=null;}if(worker!=null)worker.quitSafely();};
        if(handler!=null)handler.post(release);else release.run();
        super.onDestroy();
    }
}
