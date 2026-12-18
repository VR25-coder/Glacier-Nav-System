package com.glacier.nav;
/** App-only capture is a user-selected platform option, not an app identity guarantee. */
final class NavMode {
    private NavMode(){}
    static boolean appCaptureSupported(int sdk){return sdk>=34;}
    static boolean sendMirror(boolean active,boolean connected,boolean demo,boolean frameReady){
        return active&&connected&&!demo&&frameReady;
    }
}
