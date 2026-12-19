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
        return call(now,phone,ringName,activeName,"",confirmedStart);
    }
    Call call(long now,int phone,String ringName,String activeName,String outgoingName,long confirmedStart){
        if(phone==1 || (phone==-1&&!ringName.isEmpty())){
            String name=!ringName.isEmpty()?ringName:call.phase.equals("RINGING")?call.name:"Incoming call";
            call=new Call("RINGING",name,-1);return call;
        }
        if(phone==0){clearCall();return call;}
        if(!outgoingName.isEmpty()&&!call.phase.equals("ACTIVE")&&confirmedStart<0){call=new Call("OUTGOING",outgoingName,-1);return call;}
        if(call.phase.equals("OUTGOING")&&confirmedStart>=0&&confirmedStart<=now&&!activeName.isEmpty()){call=new Call("ACTIVE",activeName,confirmedStart);return call;}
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
        if(phone==2&&call.phase.equals("OUTGOING"))return call;
        clearCall();return call;
    }
    void clearCall(){call=new Call("IDLE","",-1);}
}
