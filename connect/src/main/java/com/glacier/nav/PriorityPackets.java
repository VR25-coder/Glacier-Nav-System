package com.glacier.nav;
import java.io.*;
import java.util.Arrays;

/** Independent, bounded channels. One GATT write at a time; newer GPS replaces queued GPS. */
final class PriorityPackets {
 static final int CHANNELS=5, MAX=8192, HEADER=3;
 static final int NAV=0, ROUTE=1, CALL=2, MUSIC=3, ROADS=4;
 private final byte[][] pending=new byte[CHANNELS][], active=new byte[CHANNELS][];
 private final int[] offset=new int[CHANNELS], sequence=new int[CHANNELS];
 synchronized void offer(int channel,byte[] data){
  if(channel<0||channel>=CHANNELS||data.length==0||data.length>MAX)throw new IllegalArgumentException();
  pending[channel]=data.clone();
 }
 synchronized byte[] next(int mtu){
  int capacity=Math.min(512,mtu-3)-HEADER;
  if(capacity<1)throw new IllegalArgumentException("MTU");
  for(int c=0;c<CHANNELS;c++){
   if(active[c]==null&&pending[c]!=null){active[c]=pending[c];pending[c]=null;offset[c]=0;sequence[c]=(sequence[c]+1)&255;}
   if(active[c]==null)continue;
   int n=Math.min(capacity,active[c].length-offset[c]);boolean first=offset[c]==0,last=offset[c]+n==active[c].length;
   byte[] p=new byte[HEADER+n];p[0]=(byte)c;p[1]=(byte)sequence[c];p[2]=(byte)((first?1:0)|(last?2:0));
   System.arraycopy(active[c],offset[c],p,HEADER,n);offset[c]+=n;if(last)active[c]=null;return p;
  }
  return null;
 }
 static final class Decoder{
  private final ByteArrayOutputStream[] partial=new ByteArrayOutputStream[CHANNELS];
  private final int[] seq=new int[CHANNELS];
  synchronized byte[] accept(byte[] p)throws IOException{
   if(p==null||p.length<=HEADER||p.length>512)throw new IOException("Bad packet");
   int c=p[0]&255,s=p[1]&255,flags=p[2]&255;if(c>=CHANNELS||flags>3)throw new IOException("Bad channel");
   if((flags&1)!=0){partial[c]=new ByteArrayOutputStream();seq[c]=s;}
   if(partial[c]==null||seq[c]!=s)throw new IOException("Missing packet start");
   if(partial[c].size()+p.length-HEADER>MAX){partial[c]=null;throw new IOException("Oversized frame");}
   partial[c].write(p,HEADER,p.length-HEADER);
   if((flags&2)==0)return null;
   byte[] result=partial[c].toByteArray();partial[c]=null;return result;
  }
  synchronized void clear(){Arrays.fill(partial,null);}
 }
}
