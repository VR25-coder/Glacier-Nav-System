package com.glacier.nav;
public final class NavModeTest{
    static void require(boolean value){if(!value)throw new AssertionError("Navigation mode policy");}
    public static void main(String[] args){
        require(!NavMode.appCaptureSupported(29));require(!NavMode.appCaptureSupported(33));
        require(NavMode.appCaptureSupported(34));require(NavMode.appCaptureSupported(35));
        for(int i=0;i<16;i++){boolean a=(i&1)!=0,c=(i&2)!=0,d=(i&4)!=0,f=(i&8)!=0;
            require(NavMode.sendMirror(a,c,d,f)==(i==11));}
        System.out.println("NavModeTest passed");
    }
}
