package com.glacier.nav;

/** Pure state logic; all updates happen on the notification listener's main thread. */
final class RideContinuity {
    static final long GAP_MS = 30000;
    static final class Nav {
        final String direction, distance, instruction;
        final boolean waiting;
        Nav(String d,String m,String i,boolean w){direction=d;distance=m;instruction=i;waiting=w;}
    }
    private Nav last;
    private long lastValid;
    Nav navigation(long now, boolean ended, boolean evidence, String direction, String distance, String instruction) {
        if(ended){reset();return new Nav("NONE","","",false);}
        if(!"NONE".equals(direction)){
            // A distance-only refresh must not inherit an old turn: it may be a new maneuver.
            last=new Nav(direction,distance,instruction,false);lastValid=now;return last;
        }
        if(last!=null && now-lastValid<=GAP_MS)
            return new Nav(last.direction,"—",last.instruction,true);
        if(evidence){return new Nav("UNKNOWN","—","Waiting for Google Maps directions",true);}
        reset();return new Nav("NONE","","",false);
    }
    void reset(){last=null;lastValid=0;}
    static final class Call {
        final String phase,name; final long start;
        Call(String p,String n,long s){phase=p;name=n;start=s;}
    }
    private Call call=new Call("IDLE","",-1);
    // Android telephony states: 0 idle, 1 ringing, 2 offhook; -1 unavailable.
    Call call(long now,int phone,String ringName,String activeName,long confirmedStart){
        if(phone==1 || (phone==-1&&!ringName.isEmpty())){
            String name=!ringName.isEmpty()?ringName:call.phase.equals("RINGING")?call.name:"Incoming call";
            call=new Call("RINGING",name,-1);return call;
        }
        if(phone==0&&!ringName.isEmpty()){call=new Call("RINGING",ringName,-1);return call;}
        if(phone==0&&activeName.isEmpty()){clearCall();return call;}
        if(phone==2 && (call.phase.equals("RINGING")||call.phase.equals("ACTIVE"))){
            long start=call.phase.equals("ACTIVE")?call.start:now;
            if(confirmedStart>=0 && confirmedStart<=now)start=confirmedStart;
            String name=!activeName.isEmpty()?activeName:call.name;
            call=new Call("ACTIVE",name,start);return call;
        }
        // Notification-only fallback: only an explicitly connected call with a chronometer
        // or an observed ringing -> ongoing transition is eligible for a timer.
        if(!activeName.isEmpty() && (confirmedStart>=0 || call.phase.equals("RINGING") || call.phase.equals("ACTIVE"))){
            long start=confirmedStart>=0?confirmedStart:call.phase.equals("ACTIVE")?call.start:now;
            call=new Call("ACTIVE",activeName,start);return call;
        }
        clearCall();return call;
    }
    /** Cellular states independent of notification permission. Do not infer connection time from offhook alone. */
    static final class NativeCall {
        private int state=-1;
        private long answered=-1;
        synchronized void update(int next,long now){
            if(next!=state){
                if(next==2&&state==1)answered=now;
                else if(next!=2)answered=-1;
                state=next;
            }
        }
        synchronized Call combined(String phase,String name,long start){
            if(state==1)return new Call("RINGING","RINGING".equals(phase)&&!name.isEmpty()?name:"Incoming call",-1);
            if(state==2){
                if("ACTIVE".equals(phase))return new Call("ACTIVE",name.isEmpty()?"Call":name,start>=0?start:answered);
                if(answered>=0)return new Call("ACTIVE","RINGING".equals(phase)&&!name.isEmpty()?name:"Call",answered);
                if("OUTGOING".equals(phase))return new Call("OUTGOING",name,-1);
                return new Call("CALLING","Call in progress",-1);
            }
            return new Call(phase,name,start);
        }
        synchronized void reset(){state=-1;answered=-1;}
    }
    void clearCall(){call=new Call("IDLE","",-1);}
}
