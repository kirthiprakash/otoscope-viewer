package local.otoscope.viewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.Manifest;
import android.content.pm.PackageManager;
import android.os.*;
import android.content.*;
import android.graphics.*;
import android.net.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.*;

public final class ViewerActivity extends Activity {
    private TextView status, counter;
    private ImageView image;
    private Button save;
    private CameraStream stream;
    private DemoCamera demo;
    private CameraConnection connectionManager;
    private byte[] lastJpeg;
    private Bitmap displayed;
    private volatile int generation;
    private int rotation, frames;
    private boolean mirrored, active, demoMode;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService streams = Executors.newSingleThreadExecutor();

    private int dp(int n) { return (int)(getResources().getDisplayMetrics().density*n); }
    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color); return v;
    }
    private Button button(LinearLayout row, String title, View.OnClickListener action) {
        Button b = new Button(this); b.setText(title); b.setTextSize(12); b.setAllCaps(false);
        row.addView(b, new LinearLayout.LayoutParams(0, dp(52), 1)); b.setOnClickListener(action); return b;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(13,26,40)); getWindow().setNavigationBarColor(Color.rgb(13,26,40));
        LinearLayout root = new LinearLayout(this); root.setOrientation(1); root.setPadding(dp(18),dp(18),dp(18),dp(12)); root.setBackgroundColor(Color.rgb(13,26,40));
        root.addView(label("Otoscope Viewer", 27, Color.WHITE));
        root.addView(label("Wireless camera • Photos stay on your phone", 13, Color.rgb(145,180,195)));
        status = label("Ready. Try Demo with Wi-Fi off.", 15, Color.rgb(90,225,195)); status.setPadding(0,dp(18),0,dp(12)); root.addView(status);
        image = new ImageView(this); image.setScaleType(ImageView.ScaleType.MATRIX); image.setBackgroundColor(Color.rgb(6,13,20));
        image.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> transform());
        root.addView(image, new LinearLayout.LayoutParams(-1,0,1));
        counter = label("No live image",12,Color.LTGRAY); counter.setPadding(0,dp(8),0,dp(8)); root.addView(counter);
        LinearLayout connection = new LinearLayout(this); root.addView(connection);
        button(connection,"Connect camera",v -> connect(false)); button(connection,"Demo",v -> connect(true)); button(connection,"Disconnect",v -> connectionManager.pause());
        LinearLayout tools = new LinearLayout(this); root.addView(tools);
        save = button(tools,"Save photo",v -> savePhoto()); save.setEnabled(false);
        button(tools,"Rotate",v -> { rotation = (rotation+90)%360; transform(); });
        button(tools,"Mirror",v -> { mirrored = !mirrored; transform(); });
        LinearLayout settingsRow = new LinearLayout(this);root.addView(settingsRow);
        button(settingsRow,"Camera settings",v -> cameraSettings());
        TextView help = label("Set your camera Wi-Fi name privately in Camera settings. Automatic detection works while this app is open. Demo works offline.",12,Color.rgb(145,180,195)); help.setPadding(0,dp(12),0,0); root.addView(help);
        setContentView(root);
        connectionManager=new CameraConnection(this,ui,new CameraConnection.Listener(){
            public void status(String text){status.setText(text);}
            public void connected(Network network){beginStream(network,false);}
            public void released(){disconnect();}
        });
        // This launch option can only start the localhost simulation.
        if (getIntent().getBooleanExtra("demo",false)) ui.post(() -> connect(true));
    }
    private void transform() {
        if(displayed==null || image.getWidth()==0 || image.getHeight()==0)return;
        float w=displayed.getWidth(), h=displayed.getHeight();
        boolean quarter=rotation%180!=0;
        float fit=Math.min(image.getWidth()/(quarter?h:w),image.getHeight()/(quarter?w:h));
        Matrix matrix=new Matrix();matrix.postTranslate(-w/2,-h/2);
        matrix.postRotate(rotation);matrix.postScale(mirrored?-fit:fit,fit);
        matrix.postTranslate(image.getWidth()/2f,image.getHeight()/2f);image.setImageMatrix(matrix);
    }
    private void clearImage() {
        lastJpeg=null; save.setEnabled(false); image.setImageDrawable(null);
        displayed=null;
    }
    private void disconnect() {
        generation++; active=false;
        if(stream!=null) { stream.stop(); stream=null; }
        if(demo!=null) { demo.stop(); demo=null; }
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        clearImage(); status.setText("Disconnected"); counter.setText("No live image");
    }
    private void connect(boolean simulated) {
        connectionManager.pause();disconnect();
        if(simulated){beginStream(null,true);return;}
        if(connectionManager.name().isEmpty()){cameraSettings();return;}
        if(!connectionManager.permissionGranted()){requestScanPermission();return;}
        connectionManager.connectNow();
    }
    private void beginStream(Network selectedNetwork,boolean simulated) {
        disconnect(); final int token=generation; frames=0;
        try {
            CameraStream.Binder binder=null;
            if (simulated) { demo=new DemoCamera(); new Thread(demo,"demo-camera").start(); }
            else {
                if(selectedNetwork==null){status.setText("Camera Wi-Fi is not connected.");return;}
                binder=s -> selectedNetwork.bindSocket(s);
            }
            active=true; demoMode=simulated; final boolean isDemo=simulated;
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stream=new CameraStream(InetAddress.getByName(simulated?"127.0.0.1":"192.168.10.1"),7080,binder,new CameraStream.Listener(){
                public void status(String text) { ui.post(() -> {if(token==generation) status.setText((isDemo?"Demo • ":"")+text);}); }
                public void frame(byte[] jpeg) {
                    if(token!=generation||!active)return;
                    if(!isDemo)connectionManager.frame();
                    if(!pending.compareAndSet(false,true)) return;
                    BitmapFactory.Options info=new BitmapFactory.Options(); info.inJustDecodeBounds=true;
                    BitmapFactory.decodeByteArray(jpeg,0,jpeg.length,info);
                    Bitmap bitmap=null;
                    if(info.outWidth>0 && info.outHeight>0 && info.outWidth<=4096 && info.outHeight<=4096 && (long)info.outWidth*info.outHeight<=12_000_000)
                        bitmap=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
                    final Bitmap frame=bitmap;
                    ui.post(() -> { try {
                        if(token!=generation || !active) {if(frame!=null)frame.recycle();return;}
                        if(frame==null)return;
                        displayed=frame; image.setImageBitmap(frame); transform();
                        lastJpeg=jpeg; save.setEnabled(true); frames++;
                        status.setText(isDemo?"Demo running • simulated camera":"Live camera");
                        counter.setText(frame.getWidth()+" × "+frame.getHeight()+"  •  "+frames+" frames"+(isDemo?"  •  DEMO":""));
                    } finally {pending.set(false);} });
                }
            });
            streams.execute(stream);
        } catch(Exception e) { disconnect(); status.setText("Could not start: "+e.getClass().getSimpleName()+". Try again."); }
    }
    private void requestScanPermission(){
        new AlertDialog.Builder(this).setTitle("Find camera Wi-Fi")
                .setMessage("Android requires precise location permission and the phone’s Location setting to scan nearby Wi-Fi. This app uses scan results only to match your camera. It does not request your coordinates or send scan results anywhere.")
                .setPositiveButton("Continue",(d,w) -> requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},41))
                .setNegativeButton("Cancel",null).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==41){if(connectionManager.permissionGranted())connectionManager.connectNow();else status.setText("Precise location permission is needed for camera detection. Demo remains available.");}
    }
    private void cameraSettings(){
        connectionManager.pause();disconnect();
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(22),dp(8),dp(22),dp(8));
        EditText name=new EditText(this);name.setSingleLine();name.setHint("Exact camera Wi-Fi name");name.setText(connectionManager.name());box.addView(name);
        CheckBox automatic=new CheckBox(this);automatic.setText("Connect automatically while viewer is open");automatic.setChecked(connectionManager.enabled());box.addView(automatic);
        box.addView(label("The name stays in private app settings. No network names, photos or scan results are uploaded. Android may ask you to approve the camera connection once.",13,Color.LTGRAY));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Camera settings").setView(box)
                .setNegativeButton("Cancel",null).setNeutralButton("Phone Location",(d,w) -> startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setPositiveButton("Save",null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String ssid=name.getText().toString();
            if(!CameraConnection.validName(ssid)){name.setError("Enter the exact name, up to 32 bytes.");return;}
            connectionManager.configure(ssid,automatic.isChecked());dialog.dismiss();
            if(automatic.isChecked()&&!connectionManager.permissionGranted())requestScanPermission();
            else status.setText(automatic.isChecked()?"Waiting for camera Wi-Fi…":"Saved privately. Tap Connect to use the camera.");
        }));dialog.show();
    }
    private void savePhoto() {
        final byte[] jpeg=lastJpeg; if(jpeg==null)return;
        final int savedRotation=rotation;final boolean savedMirror=mirrored, savedDemo=demoMode;
        save.setEnabled(false);
        new Thread(() -> {
            Uri uri=null; String result;
            try {
                byte[] photo=jpeg;
                if(savedRotation!=0 || savedMirror){
                    Bitmap source=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
                    if(source==null)throw new IOException("Invalid frame");
                    Matrix matrix=new Matrix();matrix.postRotate(savedRotation);matrix.postScale(savedMirror?-1:1,1);
                    Bitmap oriented=Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),matrix,true);
                    ByteArrayOutputStream encoded=new ByteArrayOutputStream();oriented.compress(Bitmap.CompressFormat.JPEG,95,encoded);photo=encoded.toByteArray();
                    if(oriented!=source)oriented.recycle();source.recycle();
                }
                ContentValues values=new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME,(savedDemo?"Otoscope_DEMO_":"Otoscope_")+new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date())+".jpg");
                values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Otoscope"); values.put(MediaStore.Images.Media.IS_PENDING,1);
                uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
                if(uri==null)throw new IOException("Gallery unavailable");
                try(OutputStream out=getContentResolver().openOutputStream(uri)){ if(out==null)throw new IOException();out.write(photo); }
                values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(uri,values,null,null);
                result="Saved to Pictures/Otoscope";
            }catch(Exception e){ if(uri!=null)getContentResolver().delete(uri,null,null);result="Could not save photo"; }
            final String message=result;ui.post(() -> {save.setEnabled(lastJpeg!=null);Toast.makeText(this,message,Toast.LENGTH_LONG).show();});
        },"save-photo").start();
    }
    @Override protected void onStart(){super.onStart();connectionManager.start();}
    @Override protected void onStop(){connectionManager.stop();disconnect();super.onStop();}
    @Override protected void onDestroy(){super.onDestroy();streams.shutdown();}
}
