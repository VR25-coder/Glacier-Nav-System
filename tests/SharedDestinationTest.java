package com.glacier.nav;
public class SharedDestinationTest {
 static void eq(double[] p){if(p[0]!=21.1458||p[1]!=79.0882)throw new AssertionError("wrong destination");}
 static void bad(String s,SharedDestination.Redirect r)throws Exception{try{SharedDestination.resolve(s,r);throw new AssertionError("accepted "+s);}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
   String pin="https://www.google.com/maps/place/A/@20,78,17z/data=!4m6!3m5!1sabc!8m2!3d21.1458!4d79.0882";
   eq(SharedDestination.resolve("Place name\n"+pin,u->{throw new AssertionError("unexpected network");}));
   eq(SharedDestination.resolve("https://maps.app.goo.gl/abc",u->pin));
   eq(SharedDestination.resolve("https://maps.app.goo.gl/abc",u->u.getPath().equals("/abc")?"/def":pin));
   eq(SharedDestination.resolve("https://www.google.com/maps/place/21.1458,79.0882",u->null));
   eq(SharedDestination.resolve("Destination\nhttps://www.google.com/maps/search/?api=1&query=21.1458%2C79.0882",u->null));
   bad("https://maps.app.goo.gl/abc",u->"https://evil.example/maps?q=21,79");bad("https://maps.app.goo.gl/abc",u->u.toString());bad("https://www.google.com/maps/@21,79,17z",u->null);bad("https://www.google.com/maps/place/A/data=!3d21!4d79!3d22!4d80",u->null);bad("https://maps.app.goo.gl/abc",u->null);bad("https://www.google.com/maps/dir/a/b/@21,79,17z",u->null);
   if(!SharedDestination.placeName("https://www.google.com/maps/place/Nagpur+Railway+Station").equals("Nagpur Railway Station"))throw new AssertionError("place name");
   if(!SharedDestination.placeName("https://www.google.com/maps/search/?api=1&query=Central+Museum").equals("Central Museum"))throw new AssertionError("named search");
   if(!SharedDestination.placeName("https://www.google.com/maps/@21,79,17z").isEmpty())throw new AssertionError("camera name");
   if(!SharedDestination.placeName("https://www.google.com/maps/search/?api=1&query=21.1458%2C79.0882").isEmpty())throw new AssertionError("coordinate name");
   if(!SharedDestination.placeName("https://evil.example/maps/place/Museum").isEmpty())throw new AssertionError("foreign link");
   String shortWithTracking="https://maps.app.goo.gl/example?g_st=ac";
   eq(SharedDestination.resolve(shortWithTracking,u->u.getRawQuery()!=null?null:pin));
   eq(SharedDestination.resolve("https://maps.app.goo.gl/example",u->"https://www.google.com/url?q="+java.net.URLEncoder.encode(pin,"UTF-8")));
   eq(SharedDestination.resolve("https://www.google.com/maps/search/21.1458,79.0882",u->null));
   if(!SharedDestination.inspect("https://maps.app.goo.gl/example",u->"https://www.google.com/maps/search/Central+Museum").name.equals("Central Museum"))throw new AssertionError("named redirect");
   if(SharedDestination.inspect("https://maps.app.goo.gl/example",u->null).point!=null)throw new AssertionError("opaque coordinates guessed");
   System.out.println("SharedDestinationTest passed");
 }
}
