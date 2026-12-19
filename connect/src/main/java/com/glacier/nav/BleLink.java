package com.glacier.nav;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.ParcelUuid;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;

@SuppressWarnings({"MissingPermission","deprecation"})
final class BleLink {
 static final UUID SERVICE=UUID.fromString("1a7e5400-9a5b-4ac1-9a91-474c41434945");
 static final UUID DATA=UUID.fromString("1a7e5401-9a5b-4ac1-9a91-474c41434945");
 /** Admin is GATT client; writes with response, one at a time. */
 static final class Client implements AutoCloseable {
  private BluetoothGatt gatt;
  private BluetoothGattCharacteristic characteristic;
  private boolean connected,discovered,mtuFinished,writeFinished,failed,closed;
  private int mtu=23;
  private final BluetoothGattCallback callbacks=new BluetoothGattCallback(){
   @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){synchronized(Client.this){
    if(closed)return;
    if(status!=BluetoothGatt.GATT_SUCCESS||state==BluetoothProfile.STATE_DISCONNECTED){failed=true;}else if(state==BluetoothProfile.STATE_CONNECTED){connected=true;}Client.this.notifyAll();}}
   @Override public void onServicesDiscovered(BluetoothGatt g,int status){synchronized(Client.this){
    BluetoothGattService s=g.getService(SERVICE);characteristic=s==null?null:s.getCharacteristic(DATA);discovered=status==BluetoothGatt.GATT_SUCCESS&&characteristic!=null;failed|=!discovered;Client.this.notifyAll();}}
   @Override public void onMtuChanged(BluetoothGatt g,int value,int status){synchronized(Client.this){if(status==BluetoothGatt.GATT_SUCCESS)mtu=value;mtuFinished=true;Client.this.notifyAll();}}
   @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){synchronized(Client.this){writeFinished=true;failed|=status!=BluetoothGatt.GATT_SUCCESS;Client.this.notifyAll();}}
  };
  interface Ready{boolean ready();}
  private synchronized void await(Ready r,long timeout)throws Exception{
   long until=SystemClock.elapsedRealtime()+timeout;
   while(!closed&&!failed&&!r.ready()){long left=until-SystemClock.elapsedRealtime();if(left<=0)throw new IOException("BLE operation timeout");wait(left);}
   if(closed||failed)throw new IOException("BLE disconnected");
  }
  void connect(Context c,BluetoothDevice peer)throws Exception{
   synchronized(this){if(closed)throw new IOException("Closed");gatt=peer.connectGatt(c,false,callbacks,BluetoothDevice.TRANSPORT_LE);if(gatt==null)throw new IOException("BLE unavailable");}
   await(()->connected,12000);
   if(!gatt.discoverServices())throw new IOException("Discovery failed");await(()->discovered,8000);
   if(gatt.requestMtu(247))await(()->mtuFinished,5000);
   gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED);
  }
  synchronized int mtu(){return mtu;}
  synchronized void write(byte[] packet)throws Exception{
   if(closed||failed)throw new IOException("BLE disconnected");
   writeFinished=false;characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);characteristic.setValue(packet);
   if(!gatt.writeCharacteristic(characteristic))throw new IOException("GATT busy");
   await(()->writeFinished,4000);
  }
  @Override public synchronized void close(){closed=true;notifyAll();if(gatt!=null){gatt.disconnect();gatt.close();gatt=null;}}
 }
 /** NAV receiver advertises a private encrypted GATT service, accepts selected bonded Admin only. */
 static final class Server implements AutoCloseable {
  private final Context context;private final String peer;
  private final Consumer<JSONObject> data;private final Consumer<String> message;
  private final PriorityPackets.Decoder decoder=new PriorityPackets.Decoder();
  private final BleFrames.Merge merge=new BleFrames.Merge();
  private BluetoothGattServer server;private BluetoothLeAdvertiser advertiser;
  private boolean closed;
  private final AdvertiseCallback advertising=new AdvertiseCallback(){
   @Override public void onStartSuccess(AdvertiseSettings s){synchronized(Server.this){if(!closed)message.accept("BLE ready · start Admin sharing");}}
   @Override public void onStartFailure(int error){synchronized(Server.this){if(!closed)message.accept("BLE advertising failed ("+error+") · try Classic Bluetooth");}}
  };
  Server(Context c,String p,Consumer<JSONObject> d,Consumer<String> m){context=c;peer=p;data=d;message=m;}
  private boolean allowed(BluetoothDevice d){return peer.equalsIgnoreCase(d.getAddress())&&d.getBondState()==BluetoothDevice.BOND_BONDED;}
  private final BluetoothGattServerCallback callback=new BluetoothGattServerCallback(){
   @Override public void onServiceAdded(int status,BluetoothGattService s){synchronized(Server.this){
    if(closed)return;if(status!=BluetoothGatt.GATT_SUCCESS){message.accept("BLE service setup failed");return;}
    try{advertiser.startAdvertising(new AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).setConnectable(true).setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).build(),new AdvertiseData.Builder().addServiceUuid(new ParcelUuid(SERVICE)).build(),advertising);}catch(RuntimeException e){message.accept("BLE advertising unavailable");}
   }}
   @Override public void onConnectionStateChange(BluetoothDevice d,int status,int state){synchronized(Server.this){
    if(closed||server==null)return;if(!allowed(d)){if(state==BluetoothProfile.STATE_CONNECTED)server.cancelConnection(d);return;}
    decoder.clear();merge.reset();
    message.accept(state==BluetoothProfile.STATE_CONNECTED?"BLE connected · waiting for live data":"BLE disconnected · waiting to reconnect");
   }}
   @Override public void onCharacteristicWriteRequest(BluetoothDevice d,int request,BluetoothGattCharacteristic c,boolean prepared,boolean response,int offset,byte[] value){synchronized(Server.this){
    if(closed||server==null)return;int result=BluetoothGatt.GATT_FAILURE;JSONObject frame=null;
    if(allowed(d)&&DATA.equals(c.getUuid())&&!prepared&&offset==0){
     try{byte[] complete=decoder.accept(value);if(complete!=null)frame=merge.accept(value[0]&255,complete,SystemClock.elapsedRealtime());result=BluetoothGatt.GATT_SUCCESS;}catch(Exception e){decoder.clear();merge.reset();}
    }
    if(response)server.sendResponse(d,request,result,0,null);
    if(frame!=null)data.accept(frame);
   }}
  };
  synchronized void start(){
   try{
    BluetoothManager manager=context.getSystemService(BluetoothManager.class);BluetoothAdapter adapter=manager.getAdapter();
    advertiser=adapter.getBluetoothLeAdvertiser();if(advertiser==null)throw new IllegalStateException("No advertiser");
    server=manager.openGattServer(context,callback);if(server==null)throw new IllegalStateException("No GATT server");
    BluetoothGattService s=new BluetoothGattService(SERVICE,BluetoothGattService.SERVICE_TYPE_PRIMARY);
    s.addCharacteristic(new BluetoothGattCharacteristic(DATA,BluetoothGattCharacteristic.PROPERTY_WRITE,BluetoothGattCharacteristic.PERMISSION_WRITE_ENCRYPTED));
    if(!server.addService(s))throw new IllegalStateException("Service busy");
   }catch(RuntimeException e){message.accept("BLE unavailable · try Classic Bluetooth");close();}
  }
  @Override public synchronized void close(){closed=true;if(advertiser!=null)try{advertiser.stopAdvertising(advertising);}catch(RuntimeException ignored){}if(server!=null){server.close();server=null;}decoder.clear();merge.reset();}
 }
}
