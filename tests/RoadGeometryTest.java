package com.glacier.nav;
public class RoadGeometryTest {
    static void ok(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    public static void main(String[] args){
        double[] cross={78.99,21,79.01,21,1};
        ok(RoadGeometry.distance(cross,79,21)<.1,"distance to segment rather than endpoints");
        double[] far={80,22,80.001,22,0};
        double[] invalid={Double.NaN,21,79,21,0};
        double[][] near=RoadGeometry.nearby(new double[][]{far,invalid,cross},79,21);
        ok(near.length==1&&near[0]==cross,"nearby filtering and invalid rejection");
        double[][] many=new double[500][];for(int i=0;i<many.length;i++)many[i]=new double[]{79+i*.00001,21,79+i*.00001,21.001,0};
        near=RoadGeometry.nearby(many,79,21);
        ok(near.length==RoadGeometry.MAX_SEGMENTS&&near[0]==many[0],"nearest first and bounded payload count");
        ok(Math.abs(RoadGeometry.decode(RoadGeometry.encode(79.1234567))-79.1234567)<.000001,"coordinate round trip");
        ok(RoadGeometry.distance(new double[]{179.99,0,-179.99,0,1},180,0)<.1,"antimeridian distance");
        ok(!RoadGeometry.valid(new double[]{79,21,79,21,0}),"zero-length segment rejected");
        System.out.println("PASS: actual-road segment distance, filtering, packet count, coordinate encoding");
    }
}
