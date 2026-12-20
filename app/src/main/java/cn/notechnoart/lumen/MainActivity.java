package cn.notechnoart.lumen;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.hardware.*;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.notechnoart.lumen.MeterArt.*;
import static cn.notechnoart.lumen.Photometry.*;

public final class MainActivity extends Activity implements SensorEventListener, CameraMeter.Listener {
    static final int REQUEST_CAM=17;
    SharedPreferences prefs;
    Widgets ui;
    SensorManager sm;
    Sensor sensor;
    CameraMeter meter;
    CctMeter cct;
    TemperatureView temperature;
    double kelvin=NONE;
    String temperatureHint=CctMeter.GUIDE;
    boolean temperatureWarning;
    boolean active, locked, denied, averaged, clipped;
    double rawLux=NONE, rawNit=NONE, luxGain, nitGain;
    String description="", warning="", camState="正在准备相机";
    TextureView texture;
    Scale scale;
    TextView evTitle, evValue, guide, stateLabel;
    Button hold,retry;
    static final int AVERAGE=0, LUX=1, NIT=2, TEMPERATURE=3;
    int mode=AVERAGE;
    final Button[] tabs=new Button[4];
    FrameLayout selector;
    View marker, centerFrame;
    ScrollView scrolling;
    LinearLayout cameraLayout;
    AmbientView ambient;
    TextView cameraSettings;
    String luxState;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=getSharedPreferences("meter",MODE_PRIVATE);
        ui=new Widgets(this);ui.opaque=prefs.getBoolean("opaque",false);
        sm=getSystemService(SensorManager.class);sensor=sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        luxGain=readGain("lux");nitGain=readGain("nit");
        mode=state==null?prefs.getInt("mode",AVERAGE):state.getInt("mode",AVERAGE);
        if(mode<AVERAGE||mode>TEMPERATURE)mode=AVERAGE;
        if(state!=null && state.getBoolean("held")){
            locked=true;rawLux=state.getDouble("light",NONE);
            kelvin=state.getDouble("kelvin",NONE);
            temperatureHint=state.getString("cctHint",CctMeter.GUIDE);
            temperatureWarning=state.getBoolean("cctWarning");
            rawNit=state.getDouble("luminance",NONE);description=state.getString("param","");
            warning=state.getString("note","");averaged=state.getBoolean("averaged");clipped=state.getBoolean("limit");
        }
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        buildScreen();
        meter=new CameraMeter(this,texture,this);
        cct=new CctMeter(sm,(k,hint,warn)->{
            if(!active||locked||mode!=TEMPERATURE)return;
            if(Double.compare(kelvin,k)==0&&hint.equals(temperatureHint)&&warn==temperatureWarning)return;
            kelvin=k;temperatureHint=hint;temperatureWarning=warn;
            paint();
        });
        showMode(false);
        paint();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("mode",mode);out.putBoolean("held",locked);
        if(locked){
            out.putDouble("kelvin",kelvin);out.putString("cctHint",temperatureHint);
            out.putBoolean("cctWarning",temperatureWarning);
            out.putDouble("light",rawLux);out.putDouble("luminance",rawNit);
            out.putString("param",description);out.putString("note",warning);
            out.putBoolean("averaged",averaged);out.putBoolean("limit",clipped);
        }
    }
    double readGain(String key) {
        double value=Double.longBitsToDouble(prefs.getLong(key,Double.doubleToLongBits(1)));
        return valid(value)&&value>=.01&&value<=100?value:1;
    }
    void applyTransparency(){
        selector.setBackground(ui.glass(36));
        stateLabel.setBackground(ui.shape(ui.flat()?0xff10161d:0xcd10161d,22));
    }
    int dp(float n){return ui.dp(n);}
    void buildScreen(){
        LinearLayout root=ui.group(false);
        GradientDrawable ground=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff19232e,BG,0xff0c1117});
        root.setBackground(ground);
        if(Build.VERSION.SDK_INT>=30)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
        });
        int sw=getResources().getConfiguration().screenWidthDp;
        int sh=getResources().getConfiguration().screenHeightDp;
        boolean shortScreen=sh<750;
        int outer=sw<360?15:21;
        LinearLayout bar=ui.group(true);bar.setPadding(dp(outer),0,dp(outer-6),0);
        TextView name=ui.text("光尺",23,TEXT,true);ui.icon(name,BADGE,SUN,28);
        ui.add(bar,name,0,WRAP_CONTENT,1,0);
        Switch transparency=new Switch(this);
        transparency.setText("减少透明度");transparency.setTextSize(15);
        transparency.setTextColor(TEXT);transparency.setSwitchPadding(dp(9));
        transparency.setChecked(ui.opaque);
        transparency.setOnCheckedChangeListener((v,on)->{
            ui.opaque=on;
            prefs.edit().putBoolean("opaque",on).apply();
            applyTransparency();
        });
        ui.add(bar,transparency,WRAP_CONTENT,48,0,8);
        ui.add(root,bar,shortScreen?52:62,0);
        LinearLayout row=ui.group(true);ui.pad(row,outer,0);
        selector=new FrameLayout(this);ui.pad(selector,4,4);
        marker=new View(this);marker.setBackground(ui.shape(0xffe0e7ed,30));
        ui.layer(selector,marker,1,MATCH_PARENT,Gravity.START,0);
        LinearLayout options=ui.group(true);
        String[] names={"平均曝光","照度 Lux","亮度 nit","色温 K"};
        for(int i=0;i<tabs.length;i++){
            int index=i;
            Button tab=ui.button(names[i],0,false,v->switchMode(index));
            tab.setBackground(ui.interactive(ui.shape(Color.TRANSPARENT,30),30,false));
            ui.pad(tab,1,0);ui.fit(tab,11,16);
            tabs[i]=tab;ui.add(options,tab,0,MATCH_PARENT,1,0);
        }
        ui.layer(selector,options,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        selector.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int width=Math.round((r-l-2*dp(4))/(float)tabs.length);
            if(marker.getLayoutParams().width!=width){
                ViewGroup.LayoutParams lp=marker.getLayoutParams();lp.width=width;
                marker.setLayoutParams(lp);marker.setTranslationX(mode*width);
            }
        });
        ui.add(row,selector,56,0);ui.add(root,row,WRAP_CONTENT,2);
        scrolling=new ScrollView(this);
        scrolling.setVerticalScrollBarEnabled(false);scrolling.setFillViewport(true);
        LinearLayout content=ui.group(false);ui.pad(content,outer,0);
        FrameLayout body=new FrameLayout(this);
        scrolling.addView(body,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        cameraLayout=content;ambient=new AmbientView(ui);
        ui.layer(body,cameraLayout,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        ui.layer(body,ambient,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        ambient.setPadding(dp(outer),0,dp(outer),0);
        temperature=new TemperatureView(ui);
        temperature.setPadding(dp(outer),0,dp(outer),0);
        ui.layer(body,temperature,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        ui.add(root,scrolling,MATCH_PARENT,0,1,0);
        ui.add(content,new Space(this),MATCH_PARENT,14,.55f,0);
        int frameW=Math.min(sw-2*outer,Math.min(405,Math.max(155,(int)((sh-435)*.75f))));
        FrameLayout viewfinder=new FrameLayout(this);
        viewfinder.setBackground(ui.shape(0xff070a0e,20));viewfinder.setClipToOutline(true);
        ui.add(content,viewfinder,frameW,Math.round(frameW*4/3f),0,0);
        texture=new TextureView(this);ui.layer(viewfinder,texture,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        centerFrame=new CenterFrame(this);
        ui.layer(viewfinder,centerFrame,MATCH_PARENT,MATCH_PARENT,Gravity.CENTER,0);
        stateLabel=ui.text("",14,TEXT,true);stateLabel.setGravity(Gravity.CENTER);
        applyTransparency();ui.pad(stateLabel,12,4);
        FrameLayout.LayoutParams sl=new FrameLayout.LayoutParams(WRAP_CONTENT,dp(31),Gravity.TOP|Gravity.START);
        sl.leftMargin=sl.topMargin=dp(12);viewfinder.addView(stateLabel,sl);
        retry=ui.button("开启相机",0,true,v->requestCamera());
        ui.layer(viewfinder,retry,146,49,Gravity.CENTER,0);
        ui.add(content,new Space(this),MATCH_PARENT,10,1,0);
        evTitle=ui.text("画面平均  ·  EV100",17,SUB,true);evTitle.setGravity(Gravity.CENTER);
        ui.fit(evTitle,14,18);ui.add(content,evTitle,28,0);
        evValue=ui.text("—",76,SUN,true);evValue.setGravity(Gravity.CENTER);evValue.setLetterSpacing(-.03f);
        ui.fit(evValue,37,76);ui.add(content,evValue,shortScreen?82:94,0);
        scale=new Scale(this);ui.add(content,scale,43,2);
        cameraSettings=ui.text("",14,SUB,true);cameraSettings.setGravity(Gravity.CENTER);
        ui.fit(cameraSettings,11,15);ui.add(content,cameraSettings,43,2);
        guide=ui.text("",14,SUB,false);guide.setGravity(Gravity.CENTER);guide.setLineSpacing(dp(1),1);
        ui.add(content,guide,WRAP_CONTENT,6);
        // Use the viewport after system bars and the fixed control row. Some
        // Android 15 devices include both in Configuration.screenHeightDp.
        scrolling.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int free=b-t-dp(shortScreen?194:206)-Math.max(dp(24),guide.getLineHeight()+dp(4));
            int width=Math.min(Math.min(r-l-dp(outer*2),dp(405)),Math.max(dp(146),Math.round(free*.75f)));
            ViewGroup.LayoutParams params=viewfinder.getLayoutParams();
            if(width>0 && params.width!=width){
                params.width=width;params.height=Math.round(width*4/3f);
                viewfinder.setLayoutParams(params);
            }
        });
        ui.add(content,new Space(this),MATCH_PARENT,6,.6f,0);
        LinearLayout buttons=ui.group(true);
        buttons.setPadding(dp(outer),dp(7),dp(outer),dp(shortScreen?10:19));
        hold=ui.button("锁定读数",LOCK,true,v->toggleHold());
        ui.add(buttons,hold,MATCH_PARENT,56,0,0);
        ui.add(root,buttons,WRAP_CONTENT,0);
        setContentView(root);
    }
    void switchMode(int next){
        if(mode==next)return;
        stop();locked=false;mode=next;rawLux=rawNit=kelvin=NONE;
        prefs.edit().putInt("mode",mode).apply();
        showMode(true);start();
    }
    void showMode(boolean animate){
        scrolling.scrollTo(0,0);
        for(int i=0;i<tabs.length;i++){
            tabs[i].setSelected(i==mode);
            tabs[i].setTextColor(i==mode?0xff11202c:SUB);
        }
        marker.animate().cancel();
        int dest=mode*marker.getLayoutParams().width;
        if(animate&&ValueAnimator.areAnimatorsEnabled())marker.animate().translationX(dest).setDuration(155).start();
        else marker.setTranslationX(dest);
        cameraLayout.setVisibility(mode==AVERAGE||mode==NIT?View.VISIBLE:View.GONE);
        temperature.setVisibility(mode==TEMPERATURE?View.VISIBLE:View.GONE);
        ambient.setVisibility(mode==LUX?View.VISIBLE:View.GONE);
        centerFrame.setVisibility(mode==NIT?View.VISIBLE:View.GONE);
        scale.setVisibility(mode==AVERAGE?View.VISIBLE:View.GONE);
        cameraSettings.setVisibility(mode==NIT?View.VISIBLE:View.GONE);
        evTitle.setText(mode==NIT?"中央区域亮度  ·  nit":"画面平均  ·  EV100");
    }
    boolean permitted(){return checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    void requestCamera(){
        if(permitted()){stop();start();return;}
        if(denied&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)){
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
        }else requestPermissions(new String[]{Manifest.permission.CAMERA},REQUEST_CAM);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==REQUEST_CAM){denied=!permitted();if(active){stop();start();}}
    }
    @Override protected void onResume(){super.onResume();active=true;start();}
    @Override protected void onPause(){active=false;stop();super.onPause();}
    void stop(){
        sm.unregisterListener(this);meter.stop();cct.stop();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void start(){
        if(!active||locked)return;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        rawLux=rawNit=NONE;warning=description="";clipped=false;
        if(mode==TEMPERATURE){
            kelvin=NONE;temperatureHint="正在读取色温，请保持手机稳定";temperatureWarning=false;
            cct.start();paint();return;
        }
        luxState=sensor==null?"未检测到光线传感器":"等待光线传感器";
        if(mode==LUX){
            if(sensor!=null&&!sm.registerListener(this,sensor,SensorManager.SENSOR_DELAY_NORMAL))
                luxState="光线传感器暂不可用";
            paint();return;
        }
        camState="需要允许使用后置相机";
        if(permitted())meter.start(mode==NIT);
        else if(!prefs.getBoolean("asked",false)){
            prefs.edit().putBoolean("asked",true).apply();
            requestCamera();
        }
        paint();
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
    @Override public void onSensorChanged(SensorEvent e){
        if(!active||locked||mode!=LUX||e.sensor.getType()!=Sensor.TYPE_LIGHT||e.values.length==0)return;
        float n=e.values[0];rawLux=Float.isFinite(n)&&n>=0?n:NONE;
        clipped=valid(rawLux)&&sensor.getMaximumRange()>0&&rawLux>=sensor.getMaximumRange();
        paint();
    }
    @Override public void onStatus(String reason){
        if(!active||locked||(mode!=AVERAGE&&mode!=NIT))return;
        rawNit=NONE;camState=reason;paint();
    }
    @Override public void onSample(double ev100,double aperture,long exposureNs,int iso,boolean hasImage,String note){
        if(!active||locked)return;
        if(mode!=AVERAGE&&mode!=NIT)return;
        if(!hasImage){onStatus("暂时无法读取测光画面，请重试");return;}
        rawNit=luminance(ev100);description=exposure(aperture,exposureNs,iso);averaged=hasImage;warning=note;
        paint();
    }
    void toggleHold(){
        if(locked){locked=false;start();}
        else if(ready()){
            locked=true;stop();paint();
        }
    }
    boolean ready(){return valid(mode==TEMPERATURE?kelvin:mode==LUX?rawLux:rawNit);}
    void paint(){
        double value=reflectedEv(rawNit*nitGain);
        boolean ready=ready(),permission=permitted();
        if(mode==TEMPERATURE){
            temperature.setReading(kelvin,locked,temperatureHint,temperatureWarning);
        }else if(mode==LUX){
            ambient.setReading(rawLux*luxGain,locked,luxGain!=1,
                    !ready?(luxState==null?"等待光线传感器":luxState):clipped?"已达到传感器量程上限":"");
        }else{
        stateLabel.setText(locked?"●  已锁定":ready?"●  实时测光":"●  等待测光");
        stateLabel.setTextColor(locked?SUN:ready?MINT:TEXT);
        evValue.setText(mode==NIT?level(rawNit*nitGain):ev(value));
        if(mode==AVERAGE)scale.setValue(value);
        else cameraSettings.setText(ready?description:"将目标置于中央方框内");
        boolean wait=camState.startsWith("正在")||camState.startsWith("等待")||camState.startsWith("过");
        retry.setVisibility(!ready&&(!permission||!wait)?View.VISIBLE:View.GONE);
        retry.setText(permission?"重试":denied&&!shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)?"前往设置":"开启相机");
        String line=ready?warning:camState;

        if(ready&&averaged&&line.isEmpty()&&nitGain!=1)line="已校准";
        if(ready&&line.isEmpty()&&mode==NIT)line="后摄估算 · 让目标填满方框";
        guide.setText(line);
        guide.setTextColor(ready&&(!averaged||!warning.isEmpty())?SUN:SUB);
        }
        String action=locked?"继续测光":"锁定读数";
        if(!action.contentEquals(hold.getText())){
            hold.setText(action);ui.icon(hold,locked?RESUME:LOCK,INK,20);ui.align(hold);
        }
        hold.setEnabled(ready);
        hold.setAlpha(ready?1f:.42f);
    }
}
