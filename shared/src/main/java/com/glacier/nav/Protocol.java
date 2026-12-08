package com.glacier.nav;
import java.io.*;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
final class Protocol {
 static final UUID UUID_SERVICE=UUID.fromString("b79433ca-0650-43d0-958b-50bf95d52c23");
 static final int MAX=8192;
 static void send(DataOutputStream out,JSONObject data)throws IOException{
  byte[] b=data.toString().getBytes(StandardCharsets.UTF_8);
  if(b.length>MAX)throw new IOException("Oversized message");out.writeInt(b.length);out.write(b);out.flush();
 }
 static JSONObject read(DataInputStream in)throws Exception{
  int n=in.readInt();if(n<=0||n>MAX)throw new IOException("Invalid size");byte[] b=new byte[n];in.readFully(b);
  JSONObject j=new JSONObject(new String(b,StandardCharsets.UTF_8));if(j.optInt("v")!=1)throw new IOException("Protocol version mismatch");return j;
 }
 static String trim(String s,int n){if(s==null)return "";s=s.replaceAll("[\\p{Cntrl}]"," ").trim();return s.length()>n?s.substring(0,n):s;}
 static JSONObject frame(int speed,String direction,String distance,String instruction,String song,String artist,String playback,String caller,boolean demo){
  JSONObject j=new JSONObject();try{j.put("v",1);j.put("speed",speed);j.put("direction",trim(direction,16));j.put("distance",trim(distance,24));j.put("instruction",trim(instruction,140));j.put("song",trim(song,100));j.put("artist",trim(artist,100));j.put("playback",trim(playback,16));j.put("caller",trim(caller,100));j.put("demo",demo);}catch(Exception e){throw new IllegalStateException(e);}return j;
 }
 static JSONObject withRideState(JSONObject j,boolean waiting,String phase,long duration){
  try{j.put("navWaiting",waiting);j.put("callPhase",phase);j.put("callSeconds",duration);}catch(Exception e){throw new IllegalStateException(e);}return j;
 }
 static JSONObject demo(long sec){int i=(int)(sec%32);boolean ring=i>=16&&i<20,active=i>=20&&i<29;boolean waiting=i>=8&&i<12;return withRideState(frame(48+i,i<16?"RIGHT":"LEFT",waiting?"—":(400-i*10)+" m",i<16?"Turn right onto Maple Ave":"Turn left onto Lake Road","Midnight Drive","The Atlas","PLAYING",ring||active?"Demo caller":"",true),waiting,ring?"RINGING":active?"ACTIVE":"IDLE",active?i-20:-1);}
}
