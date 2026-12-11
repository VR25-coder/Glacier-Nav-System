package com.glacier.nav;
public class DestinationInputTest {
    static void ok(String s,double a,double b){double[] p=DestinationInput.parse(s);if(Math.abs(p[0]-a)>1e-8||Math.abs(p[1]-b)>1e-8)throw new AssertionError(s);}
    static void bad(String s){try{DestinationInput.parse(s);throw new AssertionError("Accepted "+s);}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        ok("21.1458, 79.0882",21.1458,79.0882);ok("-12.5 130.1",-12.5,130.1);
        ok("https://www.google.com/maps/search/?api=1&query=21.1458%2C79.0882",21.1458,79.0882);
        ok("https://www.google.com/maps/dir/?api=1&origin=1,2&destination=21.1458,79.0882",21.1458,79.0882);
        ok("https://maps.google.com/?q=21.1458,79.0882",21.1458,79.0882);
        bad("https://maps.app.goo.gl/abc");bad("https://www.google.com/maps/@21.14,79.08,17z");bad("https://www.google.com/maps/search/?query=Nagpur");bad("https://evil.example/maps?q=21,79");bad("https://www.google.com/maps?q=21,79&destination=1,2");bad("91,79");bad("21,181");bad("NaN,10");bad("https://www.google.com/search?q=21,79");bad("21,79,5");
        System.out.println("DestinationInputTest passed");
    }
}
