package com.glacier.nav;
import java.util.Arrays;
public class PriorityPacketsTest {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception{
  PriorityPackets q=new PriorityPackets();PriorityPackets.Decoder d=new PriorityPackets.Decoder();
  byte[] road=new byte[8192];Arrays.fill(road,(byte)7);q.offer(4,road);check(d.accept(q.next(23))==null,"road begins");
  q.offer(0,new byte[]{1});q.offer(0,new byte[]{2});byte[] a=q.next(23);check(a[0]==0&&d.accept(a)[0]==2,"latest GPS preempts road");
  q.offer(2,new byte[]{3});check(d.accept(q.next(23))[0]==3,"call preempts road");
  byte[] p,result=null;while((p=q.next(23))!=null){byte[] r=d.accept(p);if(r!=null)result=r;}
  check(Arrays.equals(road,result),"road reassembly at minimum MTU");
  for(int mtu:new int[]{23,185,247,517}){byte[] src=new byte[4096];new java.util.Random(1).nextBytes(src);q.offer(1,src);result=null;while((p=q.next(mtu))!=null){byte[] r=d.accept(p);if(r!=null)result=r;}check(Arrays.equals(src,result),"MTU "+mtu);}
  try{d.accept(new byte[]{0,1,2,5});throw new AssertionError("accepted orphan");}catch(java.io.IOException expected){}
  System.out.println("Priority packet tests passed");
 }
}
