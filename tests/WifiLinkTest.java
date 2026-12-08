package com.glacier.nav;
import java.net.*;import java.nio.charset.StandardCharsets;import java.util.concurrent.*;import java.util.Arrays;
public class WifiLinkTest {
 static void ok(boolean v){if(!v)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String k=WifiLink.newKey();ok(k.length()==32);ExecutorService e=Executors.newSingleThreadExecutor();try{
   try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){byte[] route=new byte[250000];Arrays.fill(route,(byte)42);Future<?> task=e.submit(()->{try(Socket s=server.accept();WifiLink l=new WifiLink(s,k,true)){l.send("GLACIER".getBytes(StandardCharsets.UTF_8));l.send(route);}catch(Exception ex){throw new RuntimeException(ex);}});try(Socket s=new Socket(InetAddress.getLoopbackAddress(),server.getLocalPort());WifiLink l=new WifiLink(s,k,false)){ok(new String(l.read(),StandardCharsets.UTF_8).equals("GLACIER"));ok(Arrays.equals(l.read(),route));}task.get(10,TimeUnit.SECONDS);}
   try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){Future<Boolean> task=e.submit(()->{try(Socket s=server.accept();WifiLink l=new WifiLink(s,k,true)){return false;}catch(Exception expected){return true;}});boolean rejected=false;try(Socket s=new Socket(InetAddress.getLoopbackAddress(),server.getLocalPort());WifiLink l=new WifiLink(s,WifiLink.newKey(),false)){}catch(Exception expected){rejected=true;}ok(rejected&&task.get(10,TimeUnit.SECONDS));}
   System.out.println("PASS: encrypted Wi-Fi loopback, 250 KB route payload, wrong-key rejection");
  }finally{e.shutdownNow();}
 }
}
