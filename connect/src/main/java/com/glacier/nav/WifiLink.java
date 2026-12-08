package com.glacier.nav;

import java.io.*;import java.net.*;import java.nio.ByteBuffer;import java.security.*;import java.util.*;import javax.crypto.*;import javax.crypto.spec.*;
/** Local TCP, pre-shared random 128-bit key; mutual HMAC challenge and AES-GCM frames. */
final class WifiLink implements Closeable {
 static final int PORT=39404,MAX=524288;static final SecureRandom RNG=new SecureRandom();
 final Socket socket;final DataInputStream in;final DataOutputStream out;final SecretKeySpec key;final byte[] prefix;long sendSeq,recvSeq;final boolean sender;
 static String newKey(){byte[] b=new byte[16];RNG.nextBytes(b);StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
 static byte[] decode(String s){if(s==null||!s.matches("[0-9a-fA-F]{32}"))throw new IllegalArgumentException("Enter 32 hex characters");byte[] b=new byte[16];for(int i=0;i<16;i++)b[i]=(byte)Integer.parseInt(s.substring(2*i,2*i+2),16);return b;}
 static byte[] bytes(DataInputStream in,int n)throws IOException{byte[] b=new byte[n];in.readFully(b);return b;}
 static byte[] mac(byte[] key,byte label,byte[] a,byte[] b)throws GeneralSecurityException{Mac m=Mac.getInstance("HmacSHA256");m.init(new SecretKeySpec(key,"HmacSHA256"));m.update(label);m.update(a);return m.doFinal(b);}
 WifiLink(Socket s,String token,boolean sender)throws Exception{this.socket=s;this.sender=sender;byte[] k=decode(token);s.setSoTimeout(8000);s.setTcpNoDelay(true);in=new DataInputStream(new BufferedInputStream(s.getInputStream()));out=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));byte[] a=new byte[16],b=new byte[16];if(sender){a=bytes(in,16);RNG.nextBytes(b);out.write(b);out.write(mac(k,(byte)1,a,b));out.flush();if(!MessageDigest.isEqual(bytes(in,32),mac(k,(byte)2,a,b)))throw new IOException("Authentication failed");}else{RNG.nextBytes(a);out.write(a);out.flush();b=bytes(in,16);if(!MessageDigest.isEqual(bytes(in,32),mac(k,(byte)1,a,b)))throw new IOException("Authentication failed");out.write(mac(k,(byte)2,a,b));out.flush();}byte[] session=mac(k,(byte)3,a,b);key=new SecretKeySpec(Arrays.copyOf(session,16),"AES");prefix=Arrays.copyOfRange(session,16,20);}
 byte[] nonce(long seq){return ByteBuffer.allocate(12).put(prefix).putLong(seq).array();}
 byte[] crypt(int mode,long seq,byte[] bytes)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(mode,key,new GCMParameterSpec(128,nonce(seq)));c.updateAAD(new byte[]{4});return c.doFinal(bytes);}
 void send(byte[] clear)throws Exception{if(!sender||clear.length>MAX-16)throw new IOException("Invalid message");byte[] sealed=crypt(Cipher.ENCRYPT_MODE,sendSeq++,clear);out.writeInt(sealed.length);out.write(sealed);out.flush();}
 byte[] read()throws Exception{if(sender)throw new IOException("Invalid direction");int n=in.readInt();if(n<16||n>MAX)throw new IOException("Invalid frame");return crypt(Cipher.DECRYPT_MODE,recvSeq++,bytes(in,n));}
 public void close()throws IOException{socket.close();}
}
