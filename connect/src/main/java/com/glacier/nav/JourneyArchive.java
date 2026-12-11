package com.glacier.nav;
import java.io.*;
/** Private bounded archive of one planned journey and instructions. No network dependency. */
final class JourneyArchive {
    static final int MAGIC=0x474c4a31;
    static final class Data {
        final double lat,lon;final String endpoint;final long saved;final double[][] points;final double[] at;final String[] directions,instructions;final double seconds,distance;
        Data(double lat,double lon,String endpoint,long saved,double[][] points,double[] at,String[] directions,String[] instructions,double seconds,double distance){this.lat=lat;this.lon=lon;this.endpoint=endpoint;this.saved=saved;this.points=points;this.at=at;this.directions=directions;this.instructions=instructions;this.seconds=seconds;this.distance=distance;}
        boolean matches(double lat,double lon,String endpoint,long now){return this.lat==lat&&this.lon==lon&&this.endpoint.equals(endpoint)&&saved>0&&now>=saved&&now-saved<=OfflineRoadStore.MAX_AGE;}
    }
    static void validate(Data d)throws IOException{
        if(!DestinationInput.valid(d.lat,d.lon)||d.saved<=0||d.endpoint.length()>2048||!d.endpoint.startsWith("https://")||d.points.length<2||d.points.length>20000||d.at.length<1||d.at.length>10000||d.directions.length!=d.at.length||d.instructions.length!=d.at.length||!Double.isFinite(d.seconds)||d.seconds<0||!Double.isFinite(d.distance)||d.distance<=0)throw new IOException("Invalid journey");
        for(double[] p:d.points)if(p.length!=2||!RoadGeometry.coordinate(p[0],p[1]))throw new IOException("Invalid point");double[] c=RouteMath.cumulative(d.points);double prev=-1;
        for(int i=0;i<d.at.length;i++){if(!Double.isFinite(d.at[i])||d.at[i]<prev||d.at[i]<0||d.at[i]>c[c.length-1]+1||d.directions[i].length()>32||d.instructions[i].length()>1024)throw new IOException("Invalid instruction");prev=d.at[i];}
    }
    static void write(DataOutputStream out,Data d)throws IOException{validate(d);out.writeInt(MAGIC);out.writeDouble(d.lat);out.writeDouble(d.lon);out.writeUTF(d.endpoint);out.writeLong(d.saved);out.writeDouble(d.seconds);out.writeDouble(d.distance);out.writeInt(d.points.length);for(double[] p:d.points){out.writeDouble(p[0]);out.writeDouble(p[1]);}out.writeInt(d.at.length);for(int i=0;i<d.at.length;i++){out.writeDouble(d.at[i]);out.writeUTF(d.directions[i]);out.writeUTF(d.instructions[i]);}}
    static Data read(DataInputStream in)throws IOException{if(in.readInt()!=MAGIC)throw new IOException("Invalid archive");double lat=in.readDouble(),lon=in.readDouble();String endpoint=in.readUTF();long saved=in.readLong();double seconds=in.readDouble(),distance=in.readDouble();int n=in.readInt();if(n<2||n>20000)throw new IOException("Invalid route size");double[][] p=new double[n][2];for(double[] q:p){q[0]=in.readDouble();q[1]=in.readDouble();}int m=in.readInt();if(m<1||m>10000)throw new IOException("Invalid step size");double[] at=new double[m];String[] dirs=new String[m],ins=new String[m];for(int i=0;i<m;i++){at[i]=in.readDouble();dirs[i]=in.readUTF();ins[i]=in.readUTF();if(dirs[i].length()>32||ins[i].length()>1024)throw new IOException("Invalid step");}if(in.read()!=-1)throw new IOException("Trailing data");Data d=new Data(lat,lon,endpoint,saved,p,at,dirs,ins,seconds,distance);validate(d);return d;}
}
