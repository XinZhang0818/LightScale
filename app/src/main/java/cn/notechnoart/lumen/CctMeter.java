package cn.notechnoart.lumen;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;

/** Xiaomi screen-side CCT. Do not infer a colour from a lux measurement. */
final class CctMeter implements SensorEventListener {
    interface Listener { void show(double kelvin,String hint,boolean warning); }
    static final String GUIDE="屏幕朝向来光，避免遮挡顶部传感器";
    private static final String STREAM="xiaomi.sensor.front_cct_strm";
    private static final String CHANGE="xiaomi.sensor.front_cct";
    private final SensorManager sm;
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final KelvinFilter filter=new KelvinFilter();
    private final Sensor light,stream,change;
    private Sensor active;
    private double kelvin, lux;
    private boolean hasSample, lightRegistered;
    private long started;
    private final Runnable timeout=this::timedOut;
    CctMeter(SensorManager sm,Listener listener){
        this.sm=sm;
        this.listener=listener;
        light=sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        List<Sensor> sensors=sm.getSensorList(Sensor.TYPE_ALL);
        stream=find(sensors,STREAM);
        change=find(sensors,CHANGE);
    }
    private static Sensor find(List<Sensor> sensors,String name){
        for(Sensor s:sensors)
            if(!s.isWakeUpSensor()&&name.equals(s.getStringType()))return s;
        return null;
    }
    private boolean subscribe(Sensor s){
        if(s==null)return false;
        try{return sm.registerListener(this,s,200000,main);}
        catch(RuntimeException e){return false;}
    }
    void start(){
        stop();
        kelvin=lux=Double.NaN;
        started=SystemClock.elapsedRealtimeNanos();
        if(stream==null&&change==null){
            listener.show(Double.NaN,"此设备没有提供兼容的屏幕侧色温数据",true);
            return;
        }
        lightRegistered=subscribe(light);
        if(!open(stream)&&!open(change))unavailable();
    }
    private boolean open(Sensor sensor){
        if(!subscribe(sensor))return false;
        active=sensor;
        hasSample=false;
        kelvin=Double.NaN;
        filter.reset();
        listener.show(Double.NaN,"正在读取色温，请保持手机稳定",false);
        main.removeCallbacks(timeout);
        main.postDelayed(timeout,3200);
        return true;
    }
    void stop(){
        main.removeCallbacks(timeout);
        sm.unregisterListener(this);
        active=null;
        filter.reset();
    }
    private void timedOut(){
        if(active==null)return;
        if(active==stream && change!=null){
            sm.unregisterListener(this,active);
            if(open(change))return;
        }
        if(active!=null){
            kelvin=Double.NaN;
            hasSample=false;
            filter.reset();
            listener.show(Double.NaN,"未收到色温数据，请切换模式重试",true);
        }
    }
    private void unavailable(){
        stop();
        listener.show(Double.NaN,"无法访问色温传感器，请切换模式重试",true);
    }
    private boolean tooDark(){return Double.isFinite(lux)&&lux<1;}
    private void publish(){
        if(tooDark()){
            listener.show(Double.NaN,"光线太弱，请移开遮挡或靠近光源",true);
        }else if(Double.isFinite(kelvin)){
            boolean dim=lux<10;
            listener.show(kelvin,dim?"光线较弱，色温仅供参考":GUIDE,dim);
        }else if(hasSample){
            listener.show(Double.NaN,"色温读数无效，请调整手机朝向",true);
        }else{
            listener.show(Double.NaN,"正在读取色温，请保持手机稳定",false);
        }
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
    @Override public void onSensorChanged(SensorEvent event){
        if(active==null||event.values.length==0)return;
        if(event.sensor==light&&lightRegistered){
            double reading=event.values[0];
            if(!Double.isFinite(reading)||reading<0)return;
            boolean wasDark=tooDark();
            lux=reading;
            if(wasDark!=tooDark()&&active==stream){
                filter.reset();kelvin=Double.NaN;hasSample=false;
            }
            publish();
            return;
        }
        if(event.sensor!=active)return;
        boolean streaming=active==stream;
        if(streaming&&event.timestamp<started)return;
        main.removeCallbacks(timeout);
        if(streaming)main.postDelayed(timeout,2700);
        if(streaming&&tooDark()){publish();return;}
        // These two vendor-specific front CCT event formats expose K at index 0.
        // The rear CCT stream has a different layout and is never substituted.
        double value=event.values[0];
        kelvin=filter.add(value,streaming);
        hasSample=!KelvinFilter.valid(value)||Double.isFinite(kelvin);
        publish();
    }
}
