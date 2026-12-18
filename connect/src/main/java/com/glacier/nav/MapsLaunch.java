package com.glacier.nav;

import java.net.URI;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;

/** Accept only approved Google Maps links, never arbitrary external URLs. */
final class MapsLaunch {
    static String fromShare(String input,SharedDestination.Redirect redirect)throws Exception{
        if(input==null||input.length()>8192)throw new IllegalArgumentException();
        Matcher matcher=SharedDestination.URL.matcher(input);URI u=null;
        while(matcher.find()){
            URI candidate;try{candidate=URI.create(matcher.group().replaceAll("[),.;]+$",""));}catch(Exception e){continue;}
            if(SharedDestination.allowed(candidate)){if(u!=null&&!u.equals(candidate))throw new IllegalArgumentException("Share one link");u=candidate;}
        }
        if(u==null)throw new IllegalArgumentException("No Google Maps link");
        URI original=u;Set<URI> seen=new HashSet<>();
        for(int i=0;i<5&&SharedDestination.shortLink(u);i++){
            if(!seen.add(u))return original.toString();
            String next=redirect.next(u);if(next==null)return original.toString();
            URI candidate=u.resolve(next);if(!SharedDestination.allowed(candidate))return original.toString();u=candidate;
        }
        // A place name is not necessarily unique. Open the original Maps place for confirmation
        // rather than inventing a coordinate or selecting a similarly named place.
        return u.toString();
    }
}
