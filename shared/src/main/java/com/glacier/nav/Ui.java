package com.glacier.nav;
import android.Manifest;import android.app.*;import android.bluetooth.*;import android.content.*;import android.content.pm.PackageManager;import android.os.Build;import android.provider.Settings;import android.view.*;import android.widget.*;import java.util.*;
@SuppressWarnings("MissingPermission")
final class Ui {
 static boolean btAllowed(Activity a){return Build.VERSION.SDK_INT<31||a.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;}
 static BluetoothAdapter adapter(Activity a){return a.getSystemService(BluetoothManager.class).getAdapter();}
 static void settings(Activity a){a.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}
 static void toast(Activity a,String s){Toast.makeText(a,s,Toast.LENGTH_LONG).show();}
 static LinearLayout layout(Activity a){ScrollView sc=new ScrollView(a);LinearLayout l=new LinearLayout(a);l.setOrientation(1);int p=(int)(20*a.getResources().getDisplayMetrics().density);l.setPadding(p,p,p,p);sc.addView(l);a.setContentView(sc);return l;}
 static void logo(Activity a,LinearLayout l,int resource,String description){ImageView im=new ImageView(a);im.setImageResource(resource);im.setContentDescription(description);im.setScaleType(ImageView.ScaleType.FIT_CENTER);im.setBackgroundColor(0xff000000);int h=(int)(72*a.getResources().getDisplayMetrics().density);l.addView(im,new LinearLayout.LayoutParams(-1,h));}
 static TextView text(Activity a,LinearLayout l,String s,int size){TextView t=new TextView(a);t.setText(s);t.setTextSize(size);t.setPadding(0,8,0,8);l.addView(t);return t;}
 static void button(Activity a,LinearLayout l,String s,Runnable r){Button b=new Button(a);b.setText(s);b.setOnClickListener(v->r.run());l.addView(b);}
 static List<BluetoothDevice> paired(Activity a,Spinner spin,String previous){List<BluetoothDevice> devices=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();int chosen=0;
  try{BluetoothAdapter ad=adapter(a);if(btAllowed(a)&&ad!=null&&ad.isEnabled()){devices.addAll(ad.getBondedDevices());devices.sort(Comparator.comparing(BluetoothDevice::getAddress));for(int i=0;i<devices.size();i++){BluetoothDevice d=devices.get(i);labels.add((d.getName()==null?"Unknown":d.getName())+" · "+d.getAddress());if(d.getAddress().equals(previous))chosen=i;}}}catch(Exception ignored){}
  if(labels.isEmpty())labels.add("No paired devices — enable Bluetooth and pair first");ArrayAdapter<String> aa=new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,labels);spin.setAdapter(aa);spin.setSelection(chosen);return devices;
 }
}
