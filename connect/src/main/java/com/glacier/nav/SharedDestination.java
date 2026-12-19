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
    // Transport wrappers are not destinations. Unwrap only HTTPS Google Maps links.
    static URI unwrap(URI u){
        if(u==null||!"https".equalsIgnoreCase(u.getScheme())||u.getUserInfo()!=null||u.getPort()!=-1)return u;
        String h=u.getHost();if(h==null||!(h.equalsIgnoreCase("www.google.com")||h.equalsIgnoreCase("google.com")||h.equalsIgnoreCase("www.google.co.in")||h.equalsIgnoreCase("google.co.in"))||!"/url".equals(u.getPath()))return u;
        String query=u.getRawQuery();if(query==null)return u;
        URI found=null;
        for(String part:query.split("&"))try{
            String[] kv=part.split("=",2);if(kv.length!=2||!(kv[0].equals("q")||kv[0].equals("url")))continue;
            URI candidate=URI.create(URLDecoder.decode(kv[1],"UTF-8"));
            if(!allowed(candidate))throw new IllegalArgumentException("Unsupported redirect target");
            if(found!=null&&!found.equals(candidate))throw new IllegalArgumentException("Ambiguous redirect");
            found=candidate;
        }catch(java.io.UnsupportedEncodingException impossible){throw new IllegalArgumentException(impossible);}
        return found==null?u:found;
    }
    static URI link(String text){
        if(text==null||text.length()>8192)throw new IllegalArgumentException("Share one Google Maps destination link");
        Matcher m=URL.matcher(text);URI result=null;
        while(m.find()){
            URI candidate;try{candidate=unwrap(URI.create(m.group().replaceAll("[),.;]+$","")));}catch(Exception ignored){continue;}
            if(allowed(candidate)){if(result!=null&&!result.equals(candidate))throw new IllegalArgumentException("Share only one destination");result=candidate;}
        }
        if(result==null)throw new IllegalArgumentException("No supported Google Maps link");
        return result;
    }
    static URI withoutTracking(URI u){
        // Google's g_st share-source parameter is not part of the short-link token.
        if(!shortLink(u)||u.getRawQuery()==null)return u;
        StringJoiner q=new StringJoiner("&");
        for(String part:u.getRawQuery().split("&"))if(!part.startsWith("g_st=")&&!part.startsWith("utm_"))q.add(part);
        String raw=u.toString();int cut=raw.indexOf('?');
        if(cut<0)return u;
        String result=raw.substring(0,cut)+(q.length()>0?"?"+q:"");
        return URI.create(result);
    }
    static final class Import {
        final double[] point;final String name,link,reason;
        Import(double[] p,String n,String l,String r){point=p;name=n;link=l;reason=r;}
    }
    static Import inspect(String input,Redirect redirect){
        try{return new Import(DestinationInput.parse(input),"","","");}catch(IllegalArgumentException ignored){}
        URI original=link(input),u=original;Set<URI> seen=new HashSet<>();
        String reason="Link has no explicit destination coordinates";
        for(int i=0;i<=6;i++){
            if(!allowed(u)||!seen.add(u)){reason="Unsupported or repeated redirect";break;}
            try{return new Import(explicit(u),"",original.toString(),"");}catch(IllegalArgumentException ignored){}
            if(!shortLink(u)){
                String name=placeName(u.toString());
                return new Import(null,name,original.toString(),reason);
            }
            if(i==6){reason="Too many redirects";break;}
            String next=null;
            try{next=redirect.next(u);}catch(Exception e){reason="Link request failed: "+e.getClass().getSimpleName();}
            if(next==null||next.isEmpty()){
                URI stripped=withoutTracking(u);
                if(!stripped.equals(u)&&!seen.contains(stripped)){u=stripped;continue;}
                break;
            }
            try{u=unwrap(u.resolve(next));}catch(Exception e){reason="Invalid redirect";break;}
        }
        return new Import(null,"",original.toString(),reason);
    }
    static double[] resolve(String text,Redirect redirect)throws Exception{
        Import result=inspect(text,redirect);
        if(result.point!=null)return result.point;
        throw new IllegalArgumentException(result.reason);
    }
    static double[] explicit(URI u){if(!allowed(u)||shortLink(u))throw new IllegalArgumentException();try{return DestinationInput.parse(u.toString());}catch(IllegalArgumentException ignored){}
        String path=u.getPath();if(path==null)throw new IllegalArgumentException();
        if(path.startsWith("/maps/search/")){String term=path.substring("/maps/search/".length()).split("/",2)[0];return DestinationInput.parse(term);}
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
            String path=u.getRawPath();if(path==null)return "";String prefix=path.startsWith("/maps/place/")?"/maps/place/":path.startsWith("/maps/search/")?"/maps/search/":"";if(prefix.isEmpty())return "";
            String name=URLDecoder.decode(path.substring(prefix.length()).split("/",2)[0],"UTF-8").trim();
            return validName(name)?name:"";
        }catch(Exception ignored){return "";}
    }
    private static boolean validName(String value){
        if(value.length()<3||value.length()>160||value.startsWith("@")||value.startsWith("place_id:")||value.contains("://")||value.matches(".*[\\p{Cntrl}].*"))return false;
        try{DestinationInput.parse(value);return false;}catch(IllegalArgumentException ignored){return true;}
    }
    static String redirect(URI u)throws Exception{
        if(!allowed(u)||!shortLink(u))throw new IllegalArgumentException();HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();try{c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestProperty("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");c.setRequestProperty("Accept","text/html,application/xhtml+xml");int code=c.getResponseCode();return code==301||code==302||code==303||code==307||code==308?c.getHeaderField("Location"):null;}finally{c.disconnect();}
    }
}
