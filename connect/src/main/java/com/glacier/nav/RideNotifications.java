package com.glacier.nav;

import android.app.Notification;
import android.app.Person;
import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.Manifest;
import android.content.pm.PackageManager;
import android.telephony.TelephonyManager;
import android.telephony.PhoneStateListener;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;
import java.util.*;
import java.util.regex.*;

public class RideNotifications extends NotificationListenerService {
    static final class State {
        final String direction, distance, instruction, caller, callPhase;
        final boolean navWaiting; final long callStart; final String tripSummary;
        State(String d,String m,String i,String c){this(d,m,i,c,false,"IDLE",-1);}
        State(String d,String m,String i,String c,boolean w,String phase,long start){this(d,m,i,c,w,phase,start,"");}
        State(String d,String m,String i,String c,boolean w,String phase,long start,String summary){direction=d;distance=m;instruction=i;caller=c;navWaiting=w;callPhase=phase;callStart=start;tripSummary=summary;}
        String fingerprint(){return direction+"\u001f"+distance+"\u001f"+instruction+"\u001f"+caller+"\u001f"+callPhase+"\u001f"+navWaiting+"\u001f"+callStart+"\u001f"+tripSummary;}
    }
    static volatile State state=new State("NONE", "", "", "");
    static void publish(State next){State previous=state;state=next;if(!previous.fingerprint().equals(next.fingerprint()))PhoneService.navigationPulse.signal();}
    static volatile boolean available=false;
    static final class MediaInfo {
        final String title,artist,playback; final int rank;
        MediaInfo(String t,String a,String p,int r){title=clean(t);artist=clean(a);playback=p;rank=r;}
        boolean usable(){return !title.isEmpty()&&rank>0;}
        boolean same(MediaInfo other){return title.equals(other.title)&&artist.equals(other.artist)&&playback.equals(other.playback);}
    }
    static final MediaInfo NO_MEDIA=new MediaInfo("","","UNKNOWN",0);
    static volatile MediaInfo notificationMedia=NO_MEDIA;
    static String first(String... values){for(String s:values)if(s!=null&&!s.trim().isEmpty())return s;return "";}
    static String chars(CharSequence s){return s==null?"":s.toString();}
    static MediaInfo controllerMedia(MediaController c){
        try{
            PlaybackState p=c.getPlaybackState();int state=p==null?PlaybackState.STATE_NONE:p.getState();
            if(state==PlaybackState.STATE_STOPPED||state==PlaybackState.STATE_ERROR)return NO_MEDIA;
            MediaMetadata m=c.getMetadata();if(m==null)return NO_MEDIA;
            String title=first(m.getString(MediaMetadata.METADATA_KEY_TITLE),m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),chars(m.getDescription().getTitle()));
            String artist=first(m.getString(MediaMetadata.METADATA_KEY_ARTIST),m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),chars(m.getDescription().getSubtitle()));
            boolean playing=state==PlaybackState.STATE_PLAYING||state==PlaybackState.STATE_BUFFERING;
            return new MediaInfo(title,artist,playing?"PLAYING":state==PlaybackState.STATE_PAUSED?"PAUSED":"UNKNOWN",playing?4:state==PlaybackState.STATE_PAUSED?2:1);
        }catch(Exception e){return NO_MEDIA;}
    }
    @SuppressWarnings("deprecation") MediaInfo mediaNotification(Notification n){
        Bundle b=n.extras;if(b==null)return NO_MEDIA;
        MediaSession.Token token=null;try{token=b.getParcelable(Notification.EXTRA_MEDIA_SESSION);}catch(Exception ignored){}
        String template=b.getString("android.template","");
        if(token==null&&!template.contains("MediaStyle")&&!Notification.CATEGORY_TRANSPORT.equals(n.category))return NO_MEDIA;
        String title=first(text(b,Notification.EXTRA_TITLE),text(b,Notification.EXTRA_TITLE_BIG));
        String artist=first(text(b,Notification.EXTRA_TEXT),text(b,Notification.EXTRA_SUB_TEXT));
        boolean playing=hasAction(n,"(?i)^(pause|pause playback)$"),paused=hasAction(n,"(?i)^(play|resume|resume playback)$");
        if(token!=null)try{
            MediaController c=new MediaController(this,token);MediaInfo m=controllerMedia(c);
            PlaybackState ps=c.getPlaybackState();if(ps!=null&&(ps.getState()==PlaybackState.STATE_STOPPED||ps.getState()==PlaybackState.STATE_ERROR))return NO_MEDIA;
            if(m.usable())return new MediaInfo(m.title,first(m.artist,artist),m.playback,m.rank);
            if(ps!=null){playing=ps.getState()==PlaybackState.STATE_PLAYING||ps.getState()==PlaybackState.STATE_BUFFERING;paused=ps.getState()==PlaybackState.STATE_PAUSED;}
        }catch(Exception ignored){}
        // Only a media-style/transport notification can supply this fallback.
        return new MediaInfo(title,artist,playing?"PLAYING":paused?"PAUSED":"UNKNOWN",playing?3:paused?2:1);
    }
    static MediaInfo currentMedia(Context context){
        MediaInfo best=available?notificationMedia:NO_MEDIA;
        try{
            MediaSessionManager manager=context.getSystemService(MediaSessionManager.class);
            if(manager!=null)for(MediaController c:manager.getActiveSessions(new ComponentName(context,RideNotifications.class))){
                MediaInfo candidate=controllerMedia(c);
                if(candidate.usable()&&(!best.usable()||candidate.rank>=best.rank))best=candidate;
            }
        }catch(Exception ignored){}
        return best.usable()?best:NO_MEDIA;
    }

    // Local-only Maps diagnostics; never included in the Bluetooth payload.
    static volatile String mapsDiagnostic="No Maps notification seen";
    static final String MAPS="com.google.android.apps.maps";
    static final String DIST="([0-9]+(?:[.,][0-9]+)*)\\s*(km|mi|ft|yd|m|metres?|meters?|kilometres?|kilometers?|yards?|feet|miles?)\\b";
    static final Pattern START=Pattern.compile("^\\s*"+DIST, Pattern.CASE_INSENSITIVE);
    static final Pattern IN=Pattern.compile("\\bin\\s+"+DIST, Pattern.CASE_INSENSITIVE);
    static final Pattern MANEUVER=Pattern.compile("^(?:(?:in\\s+[^,;]+[,;]\\s*)?)(?:then\\s+)?(?:turn\\s+(?:(?:slightly|sharply)\\s+)?(?:left|right)|(?:keep|bear|stay)\\s+(?:to\\s+the\\s+)?(?:left|right)|(?:make|take)\\s+(?:a\\s+)?u[- ]?turn|u[- ]?turn|(?:at|enter|exit|take|go through)\\b.*\\broundabout|roundabout|continue\\b|head\\b|go straight\\b|straight\\b|slight(?:ly)?\\s+(?:left|right)|sharp\\s+(?:left|right))", Pattern.CASE_INSENSITIVE);
    static String text(Bundle b,String k){ if(b==null)return ""; CharSequence c=b.getCharSequence(k); return c==null?"":c.toString(); }
    static String clean(String s){return s==null?"":s.replace('\u00a0',' ').replace('\u202f',' ').replaceAll("\\s+"," ").trim();}
    static void add(Set<String> lines, CharSequence value){if(value==null)return;for(String x:value.toString().split("[\\r\\n]+")){x=clean(x);if(!x.isEmpty())lines.add(x);}}
    static void collect(View v,Set<String> lines){if(v instanceof TextView)add(lines,((TextView)v).getText());if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)collect(g.getChildAt(i),lines);}}
    void readViews(RemoteViews rv,Set<String> lines){if(rv==null)return;try{collect(rv.apply(this,new FrameLayout(this)),lines);}catch(RuntimeException ignored){}}
    static String direction(String line){String low=clean(line).toLowerCase(Locale.ROOT);Matcher p=MANEUVER.matcher(low);if(!p.find())return "UNKNOWN";String prefix=p.group();if(prefix.matches("(?s).*\\bu[- ]?turn\\b.*"))return "UTURN";if(prefix.contains("roundabout"))return "ROUND";if(prefix.contains("left")&&!prefix.contains("right"))return "LEFT";if(prefix.contains("right")&&!prefix.contains("left"))return "RIGHT";if(prefix.startsWith("continue")||prefix.startsWith("go straight")||prefix.startsWith("straight"))return "STRAIGHT";return "UNKNOWN";}
    static boolean summary(String line){String l=line.toLowerCase(Locale.ROOT);return l.matches(".*\\b(?:min|mins|minutes?|hours?|hrs?|eta|arrive|arrival|remaining)\\b.*")||l.matches(".*\\b[0-9]{1,2}:[0-9]{2}\\b.*");}
    static boolean action(String line){return line.matches("(?i)^(?:exit|stop|end|cancel|resume) navigation$|^(?:google maps|maps|navigation|mute|unmute|recenter)$");}
    static final class Parsed {String d="UNKNOWN", distance="", instruction="";}
    static Parsed parse(Set<String> lines){Parsed p=new Parsed();String fallback="";for(String raw:lines){String line=clean(raw);if(summary(line)||action(line))continue;Matcher m=START.matcher(line);String candidate=line;
        if(m.find()){String tail=line.substring(m.end()).replaceFirst("^[\\s·•|,;:–—-]+", "").trim();if(tail.isEmpty()||!direction(tail).equals("UNKNOWN")||!summary(tail)){if(p.distance.isEmpty())p.distance=m.group(1)+" "+m.group(2);candidate=tail;}}
        if(candidate.isEmpty())continue;String d=direction(candidate);if(!d.equals("UNKNOWN")){if(p.d.equals("UNKNOWN")){p.d=d;p.instruction=candidate;}Matcher in=IN.matcher(candidate);if(p.distance.isEmpty()&&in.find())p.distance=in.group(1)+" "+in.group(2);}
        else if(fallback.isEmpty()&&!START.matcher(candidate).find())fallback=candidate;
    }if(p.instruction.isEmpty())p.instruction=fallback;return p;}
    final RideContinuity continuity=new RideContinuity();
    final Handler handler=new Handler(Looper.getMainLooper());
    TelephonyManager telephony; PhoneStateListener phoneListener; int phoneState=-1; String knownNavKey="";
    final Runnable poll=new Runnable(){public void run(){if(available){ensurePhoneListener();refresh();handler.postDelayed(this,2000);}}};
    @SuppressWarnings("deprecation") void ensurePhoneListener(){
        if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED){stopPhoneListener();return;}
        if(phoneListener!=null)return;
        try{telephony=getSystemService(TelephonyManager.class);if(telephony==null)return;
            phoneListener=new PhoneStateListener(){@Override public void onCallStateChanged(int value,String number){phoneState=value;if(available)refresh();}};
            telephony.listen(phoneListener,PhoneStateListener.LISTEN_CALL_STATE);
        }catch(RuntimeException e){stopPhoneListener();}
    }
    @SuppressWarnings("deprecation") void stopPhoneListener(){if(telephony!=null&&phoneListener!=null)try{telephony.listen(phoneListener,PhoneStateListener.LISTEN_NONE);}catch(RuntimeException ignored){}phoneListener=null;phoneState=-1;}
    @Override public void onListenerConnected(){available=true;handler.removeCallbacks(poll);handler.post(poll);}
    @Override public void onNotificationPosted(StatusBarNotification n){if(available)refresh();}
    @Override public void onNotificationRemoved(StatusBarNotification n){if(available)refresh();}
    @Override public void onNotificationRankingUpdate(RankingMap ranking){if(available)refresh();}
    @Override public void onListenerDisconnected(){available=false;notificationMedia=NO_MEDIA;handler.removeCallbacks(poll);stopPhoneListener();continuity.reset();continuity.clearCall();knownNavKey="";mapsDiagnostic="Notification access disconnected";publish(new State("NONE","","",""));}
    @Override public void onDestroy(){onListenerDisconnected();super.onDestroy();}
    static boolean ended(String line){return clean(line).matches("(?i)^(?:you(?:'|’)?ve arrived(?: at your destination)?|you have arrived(?: at your destination)?|arrived at your destination|navigation ended|navigation stopped|navigation cancelled|navigation canceled)[.!]?$" );}
    static boolean hasAction(Notification n,String pattern){if(n.actions==null)return false;for(Notification.Action a:n.actions){if(clean(String.valueOf(a.title)).matches(pattern))return true;}return false;}
    static boolean hasAnswer(Notification n){return hasAction(n,"(?i)^(?:answer|accept)(?: call)?$");}
    static boolean hasEndNav(Notification n){return hasAction(n,"(?i)^(?:exit|stop|end|cancel) navigation$");}
    void refresh(){String d="NONE",dist="",ins="",ring="",active="";long navTime=0,ringTime=0,activeTime=0,diagTime=0,endedTime=0,confirmedStart=-1;boolean evidence=false;String selectedKey="",tripSummary="";String diag="No active Google Maps notification";StatusBarNotification[] all;
        try{all=getActiveNotifications();}catch(Exception e){all=null;}if(all==null)all=new StatusBarNotification[0];
        long now=SystemClock.elapsedRealtime();MediaInfo bestMedia=NO_MEDIA;long bestMediaTime=0;
        for(StatusBarNotification s:all){Notification n=s.getNotification();Bundle b=n.extras;String title=text(b,Notification.EXTRA_TITLE),body=text(b,Notification.EXTRA_TEXT),big=text(b,Notification.EXTRA_BIG_TEXT);String low=(title+" "+body+" "+big).toLowerCase(Locale.ROOT);
            MediaInfo candidateMedia=mediaNotification(n);if(candidateMedia.usable()&&(candidateMedia.rank>bestMedia.rank||(candidateMedia.rank==bestMedia.rank&&s.getPostTime()>=bestMediaTime))){bestMedia=candidateMedia;bestMediaTime=s.getPostTime();}
            if(MAPS.equals(s.getPackageName())){
                if(ended(title)||ended(body)||ended(big))endedTime=Math.max(endedTime,s.getPostTime());
                boolean nav=Notification.CATEGORY_NAVIGATION.equals(n.category)||hasEndNav(n);boolean candidate=nav||s.isOngoing();
                if(candidate){LinkedHashSet<String> lines=new LinkedHashSet<>();for(String k:new String[]{Notification.EXTRA_TITLE,Notification.EXTRA_TEXT,Notification.EXTRA_BIG_TEXT,Notification.EXTRA_TITLE_BIG,Notification.EXTRA_SUB_TEXT,Notification.EXTRA_SUMMARY_TEXT,Notification.EXTRA_INFO_TEXT})add(lines,text(b,k));if(b!=null){CharSequence[] rows=b.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);if(rows!=null)for(CharSequence row:rows)add(lines,row);}
                    Parsed p=parse(lines);if(p.distance.isEmpty()||p.d.equals("UNKNOWN")){readViews(n.bigContentView,lines);readViews(n.contentView,lines);p=parse(lines);}
                    for(String line:lines)if(ended(line))endedTime=Math.max(endedTime,s.getPostTime());
                    if(s.getPostTime()>=diagTime){diagTime=s.getPostTime();diag="Maps category: "+n.category+" | "+p.d+" | "+p.distance+"\n"+String.join("\n",lines);if(diag.length()>1500)diag=diag.substring(0,1500);}
                    boolean trusted=nav||(s.isOngoing()&&s.getKey().equals(knownNavKey))||(!p.d.equals("UNKNOWN")&&!p.distance.isEmpty());evidence|=trusted;
                    if(trusted&&s.getPostTime()>=navTime){
                        selectedKey=s.getKey();navTime=s.getPostTime();tripSummary=LivePulse.tripSummary(lines);
                        if(!p.distance.isEmpty()||!p.d.equals("UNKNOWN")){d=p.d;dist=p.distance.isEmpty()?"—":p.distance;ins=p.instruction.isEmpty()?"Google Maps navigation":p.instruction;}
                        else{d="NONE";dist="";ins="";}
                    }
                }else if(diagTime==0)diag="Maps notification present, but not ongoing navigation";
            }
            // CallStyle type values are stable; literal key also supports pre-API34 notifications.
            if(Notification.CATEGORY_CALL.equals(n.category)||(b!=null&&b.getInt("android.callType",0)>0)){
                int type=b==null?0:b.getInt("android.callType",0);
                boolean ringing=type==1||hasAnswer(n)||(s.isOngoing()&&(low.contains("incoming call")||low.contains("ringing")));
                boolean chrono=b!=null&&b.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER,false)&&!b.getBoolean("android.chronometerCountDown",false);
                boolean connected=!ringing&&s.isOngoing()&&(type==2||low.contains("ongoing call")||low.contains("call in progress")||low.contains("connected call")||chrono)&&!low.contains("dialing")&&!low.contains("dialling")&&!low.contains("calling…")&&!low.contains("calling...");
                String name=title.isEmpty()?"Caller":title;try{Person person=b==null?null:b.getParcelable("android.callPerson");if(person!=null&&!chars(person.getName()).isEmpty())name=chars(person.getName());}catch(Exception ignored){}
                if(ringing&&s.getPostTime()>=ringTime){ring=name;ringTime=s.getPostTime();}
                if(connected&&s.getPostTime()>=activeTime){active=name;activeTime=s.getPostTime();confirmedStart=-1;if(chrono&&n.when>0){long age=System.currentTimeMillis()-n.when;if(age>=0&&age<=86400000L&&age<=now)confirmedStart=now-age;}}
            }
        }
        if(!notificationMedia.same(bestMedia)){notificationMedia=bestMedia;PhoneService.navigationPulse.signal();}
        RideContinuity.Nav route=continuity.navigation(now,endedTime>0&&endedTime>=navTime,evidence,d,dist,ins);
        if(route.direction.equals("NONE"))knownNavKey="";else if(!selectedKey.isEmpty())knownNavKey=selectedKey;
        RideContinuity.Call call=continuity.call(now,phoneState,ring,active,confirmedStart);
        mapsDiagnostic=diag+(route.waiting?"\nRetaining route / waiting for update":"");
        publish(new State(route.direction,route.distance,route.instruction,call.name,route.waiting,call.phase,call.start,route.waiting||route.direction.equals("NONE")?"":tripSummary));
    }
}
