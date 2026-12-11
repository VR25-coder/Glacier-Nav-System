package com.glacier.nav;

import java.io.*;

/** Bounded, private, versioned road area. No tiles or routing graph. */
final class OfflineRoadStore {
    static final int MAGIC=0x474c5231, MAX=60000;
    static final long MAX_AGE=7L*24*60*60*1000;
    static final double HALF_WIDTH=5000, USABLE_RADIUS=3800;
    static final class Area {
        final double lon,lat; final long saved; final double[][] segments;
        Area(double lon,double lat,long saved,double[][] segments){this.lon=lon;this.lat=lat;this.saved=saved;this.segments=segments;}
        boolean fresh(long now){return saved>0&&now>=saved&&now-saved<=MAX_AGE;}
        boolean covers(double x,double y,long now){return fresh(now)&&RoadGeometry.coordinate(x,y)&&RouteMath.meters(new double[]{lon,lat},new double[]{x,y})<=USABLE_RADIUS;}
    }
    static void write(DataOutputStream out,Area a)throws IOException{
        if(!RoadGeometry.coordinate(a.lon,a.lat)||a.saved<=0||a.segments.length<1||a.segments.length>MAX)throw new IOException("Invalid saved area");
        out.writeInt(MAGIC);out.writeDouble(a.lon);out.writeDouble(a.lat);out.writeLong(a.saved);out.writeInt(a.segments.length);
        for(double[] s:a.segments){if(!RoadGeometry.valid(s))throw new IOException("Invalid road");for(int i=0;i<4;i++)out.writeDouble(s[i]);out.writeByte(s[4]>0?1:0);}
    }
    static Area read(DataInputStream in)throws IOException{
        if(in.readInt()!=MAGIC)throw new IOException("Unknown map cache");double lon=in.readDouble(),lat=in.readDouble();long time=in.readLong();int n=in.readInt();
        if(!RoadGeometry.coordinate(lon,lat)||time<=0||n<1||n>MAX)throw new IOException("Invalid map cache");
        double[][] roads=new double[n][5];for(double[] s:roads){for(int i=0;i<4;i++)s[i]=in.readDouble();int major=in.readUnsignedByte();if(major>1)throw new IOException("Invalid road type");s[4]=major;if(!RoadGeometry.valid(s))throw new IOException("Invalid cached road");}if(in.read()!=-1)throw new IOException("Unexpected data");return new Area(lon,lat,time,roads);
    }
}
