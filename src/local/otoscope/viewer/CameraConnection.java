package local.otoscope.viewer;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.*;
import android.net.wifi.*;
import android.os.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Requests a local camera connection; never changes saved Wi-Fi credentials. */
final class CameraConnection {
    interface Listener { void status(String text); void connected(Network network); void released(); }
    final AutoConnectPolicy policy = new AutoConnectPolicy();
    private final Context context;
    private final Handler ui;
    private final Listener listener;
    private final SharedPreferences prefs;
    private final WifiManager wifi;
    private final ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback request;
    private Network cameraNetwork;
    private boolean running, registered, manual;
    private int generation;
    private long nextScan, seenAt = -1;
    private String seenBssid;
    CameraConnection(Context context, Handler ui, Listener listener) {
        this.context=context; this.ui=ui; this.listener=listener;
        prefs=context.getSharedPreferences("camera_connection",Context.MODE_PRIVATE);
        wifi=(WifiManager)context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        connectivity=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }
    String name() { return prefs.getString("ssid",""); }
    boolean enabled() { return prefs.getBoolean("automatic",false) && !name().isEmpty(); }
    static boolean validName(String name) { return name!=null && !name.isEmpty() && name.getBytes(StandardCharsets.UTF_8).length<=32 && name.indexOf('\n')<0 && name.indexOf('\r')<0; }
    void configure(String name, boolean automatic) {
        stop(); prefs.edit().putString("ssid",name).putBoolean("automatic",automatic).apply();
        seenAt=-1;seenBssid=null;start();
    }
    boolean permissionGranted() { return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED; }
    boolean locationEnabled() {
        LocationManager locations=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
        return locations!=null && locations.isLocationEnabled();
    }
    void start() {
        if(running)return;
        running=true;manual=false;policy.resume();nextScan=0;
        context.registerReceiver(receiver,new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));registered=true;
        ui.post(poll);
    }
    void stop() {
        running=false;ui.removeCallbacks(poll);
        if(registered){context.unregisterReceiver(receiver);registered=false;}
        release(false);seenAt=-1;seenBssid=null;policy.pause();
    }
    void pause() { manual=false;policy.pause();release(true);listener.status("Automatic connection paused. Tap Connect to resume."); }
    void connectNow() {
        manual=true;policy.resume();nextScan=0;
        if(name().isEmpty()){listener.status("Set your camera Wi-Fi name in Camera settings first.");return;}
        tick();
    }
    void frame() { ui.post(() -> {if(running)policy.frame(SystemClock.elapsedRealtime());}); }
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){
            if(running && intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED,false)) { readScan();tick(); }
        }
    };
    private final Runnable poll=new Runnable(){public void run(){if(!running)return;tick();ui.postDelayed(this,1000);}};
    private void tick() {
        if(!running || (!enabled()&&!manual) || policy.phase==AutoConnectPolicy.Phase.PAUSED)return;
        if(policy.timedOut(SystemClock.elapsedRealtime())) {
            release(true);policy.released(SystemClock.elapsedRealtime());manual=false;
            listener.status("Camera stopped. Returning to normal Wi-Fi; waiting for camera.");return;
        }
        if(request!=null)return;
        if(!permissionGranted()){listener.status("Allow precise location to find nearby camera Wi-Fi. Use Camera settings.");return;}
        if(!wifi.isWifiEnabled()){listener.status("Turn on Wi-Fi to find the camera.");return;}
        if(!locationEnabled()){listener.status("Turn on phone Location for Android Wi-Fi scanning.");return;}
        long now=SystemClock.elapsedRealtime();
        if(now>=nextScan){
            nextScan=now+35000;readScan();
            try{wifi.startScan();}catch(SecurityException ignored){listener.status("Wi-Fi scan permission is unavailable.");}
        }
        if(policy.request(now,seenAt))requestCamera();
        else if(policy.phase==AutoConnectPolicy.Phase.WAITING)listener.status("Waiting for camera Wi-Fi…");
    }
    private void readScan(){
        if(!permissionGranted())return;
        try{
            List<ScanResult> results=wifi.getScanResults();long now=SystemClock.elapsedRealtime();
            if(results!=null)for(ScanResult item:results){
                String caps=item.capabilities==null?"":item.capabilities.toUpperCase(Locale.US);
                long timestamp=item.timestamp/1000;
                if(name().equals(item.SSID)&&!caps.contains("WEP")&&!caps.contains("PSK")&&!caps.contains("EAP")&&!caps.contains("SAE")
                        && timestamp>=0 && timestamp<=now && now-timestamp<=20000 && timestamp>seenAt){
                    seenAt=timestamp;seenBssid=item.BSSID;
                }
            }
        }catch(SecurityException ignored){}
    }
    private void requestCamera(){
        final int token=++generation;
        try{
            WifiNetworkSpecifier.Builder specifier=new WifiNetworkSpecifier.Builder().setSsid(name());
            if(seenBssid!=null)specifier.setBssid(MacAddress.fromString(seenBssid));
            NetworkRequest networkRequest=new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(specifier.build()).build();
            request=new ConnectivityManager.NetworkCallback(){
                @Override public void onAvailable(Network network){
                    if(token!=generation||!running)return;
                    cameraNetwork=network;policy.available(SystemClock.elapsedRealtime());manual=false;
                    listener.connected(network);
                }
                @Override public void onLost(Network network){if(token==generation&&running&&network.equals(cameraNetwork))lost();}
                @Override public void onUnavailable(){
                    if(token!=generation||!running)return;
                    release(true);policy.pause();manual=false;
                    listener.status("Camera connection not approved or unavailable. Tap Connect to retry.");
                }
            };
            listener.status("Connecting to camera. Approve Android’s request if shown.");
            connectivity.requestNetwork(networkRequest,request,ui,30000);
        }catch(RuntimeException e){release(true);policy.pause();listener.status("Could not request camera Wi-Fi. Check permissions in Camera settings.");}
    }
    private void lost(){
        release(true);policy.released(SystemClock.elapsedRealtime());manual=false;
        listener.status("Camera disconnected. Returning to normal Wi-Fi; waiting for camera.");
    }
    private void release(boolean notify){
        generation++;ConnectivityManager.NetworkCallback old=request;request=null;cameraNetwork=null;
        if(old!=null)try{connectivity.unregisterNetworkCallback(old);}catch(IllegalArgumentException ignored){}
        if(notify)listener.released();
    }
}
