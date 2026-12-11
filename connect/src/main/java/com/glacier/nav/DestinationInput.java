package com.glacier.nav;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Accept user-entered coordinates, not map camera positions or opaque short URLs. */
public final class DestinationInput {
    private static final String NUM="[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)";
    private static final Pattern PAIR=Pattern.compile("^\\s*("+NUM+")[,\\s]+("+NUM+")\\s*$");
    public static boolean valid(double lat,double lon){return Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=85&&Math.abs(lon)<=180;}
    public static double[] parse(String input){
        if(input==null||input.length()>4096)throw new IllegalArgumentException("Invalid destination");
        String raw=input.trim();Matcher m=PAIR.matcher(raw);
        if(m.matches())return pair(m);
        try{
            URI u=URI.create(raw);String host=u.getHost();
            if(!"https".equalsIgnoreCase(u.getScheme())||host==null||u.getUserInfo()!=null||u.getPort()!=-1||!(host.equalsIgnoreCase("www.google.com")||host.equalsIgnoreCase("maps.google.com")||host.equalsIgnoreCase("google.com")||host.equalsIgnoreCase("www.google.co.in")||host.equalsIgnoreCase("maps.google.co.in")))throw new IllegalArgumentException();
            String path=u.getPath();if(!host.toLowerCase(java.util.Locale.ROOT).startsWith("maps.")&&(path==null||!(path.equals("/maps")||path.startsWith("/maps/"))))throw new IllegalArgumentException();
            // Only explicit destination/query parameters; @lat,lon is often the camera, not a pin.
            String query=u.getRawQuery();double[] point=null;
            if(query!=null)for(String param:query.split("&")){String[] kv=param.split("=",2);if(kv.length!=2)continue;String k=URLDecoder.decode(kv[0],StandardCharsets.UTF_8.name());if(!k.equals("query")&&!k.equals("q")&&!k.equals("destination"))continue;Matcher found=PAIR.matcher(URLDecoder.decode(kv[1],StandardCharsets.UTF_8.name()));if(!found.matches()||point!=null)throw new IllegalArgumentException();point=pair(found);}
            if(point!=null)return point;
        }catch(Exception ignored){}
        throw new IllegalArgumentException("Copy latitude and longitude, not a short share link or map camera URL");
    }
    private static double[] pair(Matcher m){double lat=Double.parseDouble(m.group(1)),lon=Double.parseDouble(m.group(2));if(!valid(lat,lon))throw new IllegalArgumentException("Coordinates outside supported range");return new double[]{lat,lon};}
}
