package com.glacier.nav;

import java.util.Collection;
import java.util.regex.Pattern;

/** Coalesced event wake-up: send immediately when observed navigation changes,
 *  otherwise retain the one-second GPS/telemetry heartbeat. */
final class LivePulse {
    private long generation;
    synchronized long version(){return generation;}
    synchronized void signal(){generation++;notifyAll();}
    synchronized void await(long seen,long timeout)throws InterruptedException{
        if(generation==seen&&timeout>0)wait(timeout);
    }
    // Forward the original Maps summary only if it explicitly combines time
    // and distance, or is labelled remaining. Never infer trip ETA from a turn.
    private static final Pattern TIME=Pattern.compile("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:min(?:s|utes?)?|h(?:r|rs|ours?)?)\\b");
    private static final Pattern LENGTH=Pattern.compile("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:km|mi|m|ft|metres?|meters?|kilometres?|kilometers?|miles?)\\b");
    private static final Pattern REMAIN=Pattern.compile("(?i)\\bremaining\\b");
    static String tripSummary(Collection<String> lines){
        for(String raw:lines){
            if(raw==null)continue;String s=raw.trim();
            if(s.isEmpty()||s.length()>100)continue;
            boolean time=TIME.matcher(s).find(),length=LENGTH.matcher(s).find(),remaining=REMAIN.matcher(s).find();
            if((time&&length)||(remaining&&(time||length)))return s;
        }
        return "";
    }
}
