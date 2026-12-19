package com.glacier.nav;

import java.net.*;
import java.util.regex.*;
import java.util.*;

/** Resolve only Google Maps links explicitly supplied through Android Share. No camera guessing. */
final class SharedDestination {
    static final Pattern URL=Pattern.compile("https://[^\\s<>\"']+");
    static final Pattern PIN=Pattern.compile("!3d([+-]?\\d+(?:\\.\\d+)?)!4d([+-]?\\d+(?:\\.\\d+)?)");
    static boolean shortLink(URI u){String h=u.getHost();return "maps.app.goo.gl".equalsIgnoreCase(h)||("goo.gl".equalsIgnoreCase(h)&&u.getPath().startsWith("/maps/"));}
    static boolean allowed(URI u){String h=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||h==null||u.getUserInfo()!=null||u.getPort()!=-1)return false;if(shortLink(u))return true;h=h.toLowerCase(Locale.ROOT);String p=u.getPath();return (h.equals("maps.google.com")||h.equals("maps.google.co.in"))||((h.equals("google.com")||h.equals("www.google.com")||h.equals("www.google.co.in")||h.equals("google.co.in"))&&p!=null&&(p.equals("/maps")||p.startsWith("/maps/")));}
    interface Redirect {String next(URI u)throws Exception;}
    static double[] resolve(String text,Redirect redirect)throws Exception{
        if(text==null||text.length()>8192)throw new IllegalArgumentException("Share one Google Maps destination link");
        try{return DestinationInput.parse(text);}catch(IllegalArgumentException ignored){}
        Matcher m=URL.matcher(text);URI u=null;while(m.find()){String s=m.group().replaceAll("[),.;]+$","");URI candidate;try{candidate=URI.create(s);}catch(Exception ignored){continue;}if(allowed(candidate)){if(u!=null&&!u.equals(candidate))throw new IllegalArgumentException("Share only one destination");u=candidate;}}
        if(u==null)throw new IllegalArgumentException("No supported Google Maps link");
        Set<URI> seen=new HashSet<>();for(int i=0;i<=5;i++){
            if(!allowed(u)||!seen.add(u))throw new IllegalArgumentException("Unsupported Maps redirect");
            try{return explicit(u);}catch(IllegalArgumentException ignored){}
            if(!shortLink(u)||i==5)break;String next=redirect.next(u);if(next==null)break;u=u.resolve(next);
        }throw new IllegalArgumentException("Link has no explicit destination coordinates. Share a dropped pin or copy its coordinates.");
    }
    static double[] explicit(URI u){if(!allowed(u)||shortLink(u))throw new IllegalArgumentException();try{return DestinationInput.parse(u.toString());}catch(IllegalArgumentException ignored){}
        String path=u.getPath();if(path==null)throw new IllegalArgumentException();
        // Only a single place pin's data coordinates, never @camera or a multi-stop route.
        if(path.startsWith("/maps/place/")){String query=u.getRawQuery();if(query!=null&&query.matches("(?s).*(?:^|&)(?:query|q|destination)=.*"))throw new IllegalArgumentException();Matcher p=PIN.matcher(path);if(p.find()){double[] v=DestinationInput.parse(p.group(1)+","+p.group(2));if(p.find())throw new IllegalArgumentException();return v;}String place=path.substring("/maps/place/".length()).split("/",2)[0];return DestinationInput.parse(place);}
        throw new IllegalArgumentException();
    }
    /** Extract a user-confirmable place name from a resolved Google Maps URL, never from camera coordinates. */
    static String placeName(String resolved){
        try{
            URI u=URI.create(resolved);if(!allowed(u)||shortLink(u))return "";
            String q=u.getRawQuery();if(q!=null)for(String part:q.split("&")){
                String[] kv=part.split("=",2);if(kv.length!=2)continue;
                String key=URLDecoder.decode(kv[0],"UTF-8");if(!key.equals("query")&&!key.equals("q")&&!key.equals("destination"))continue;
                String value=URLDecoder.decode(kv[1],"UTF-8").trim();if(validName(value))return value;
            }
            String path=u.getRawPath();if(path==null||!path.startsWith("/maps/place/"))return "";
            String name=URLDecoder.decode(path.substring("/maps/place/".length()).split("/",2)[0],"UTF-8").trim();
            return validName(name)?name:"";
        }catch(Exception ignored){return "";}
    }
    private static boolean validName(String value){
        if(value.length()<3||value.length()>160||value.startsWith("@")||value.startsWith("place_id:")||value.contains("://")||value.matches(".*[\\p{Cntrl}].*"))return false;
        try{DestinationInput.parse(value);return false;}catch(IllegalArgumentException ignored){return true;}
    }
    static String redirect(URI u)throws Exception{
        if(!allowed(u)||!shortLink(u))throw new IllegalArgumentException();HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestProperty("User-Agent","GLACIER-NAV/0.5.8");int code=c.getResponseCode();return code==301||code==302||code==303||code==307||code==308?c.getHeaderField("Location"):null;}finally{c.disconnect();}
    }
}
