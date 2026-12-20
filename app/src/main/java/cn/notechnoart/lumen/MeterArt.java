package cn.notechnoart.lumen;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

import static cn.notechnoart.lumen.Photometry.*;

/** Lightweight, density-independent instrument artwork. No camera-frame readback. */
final class MeterArt {
    static final int TEXT = 0xfff5f6f8, SUB = 0xffb3bfca, SUN = 0xffffce71,
            BG = 0xff0e1319, INK = 0xff241b0e, MINT = 0xff73e2bd;
    static final int LOCK=5, RESUME=6, BADGE=8;
    static float d(Context c) { return c.getResources().getDisplayMetrics().density; }
    static float sp(Context c,float n) { return android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,n,c.getResources().getDisplayMetrics()); }
    static final class Mark extends Drawable {
        final int type,sz;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark(Context ctx,int type,int tint,int dp) {
            this.type=type; sz=Math.round(d(ctx)*dp); setBounds(0,0,sz,sz);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(tint);
        }
        @Override public int getIntrinsicHeight(){return sz;}
        @Override public int getIntrinsicWidth(){return sz;}
        @Override public void setAlpha(int v){p.setAlpha(v); invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void draw(Canvas c) {
            c.save(); Rect b=getBounds(); c.translate(b.left,b.top);
            c.scale(b.width()/24f,b.height()/24f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f);
            switch (type) {
                case BADGE:
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(12,12,4.8f,p);
                    p.setStrokeWidth(1.3f);
                    for(int j=0;j<16;j++) {
                        c.drawLine(12,4.7f,12,j%2==0?1.1f:2.9f,p);
                        c.rotate(22.5f,12,12);
                    }break;
                case LOCK:
                    c.drawRoundRect(4.8f,10,19.2f,21,3,3,p);
                    c.drawArc(7.6f,2,16.4f,11,180,180,false,p);
                    c.drawLine(7.6f,6.5f,7.6f,10,p); c.drawLine(16.4f,6.5f,16.4f,10,p);
                    c.drawLine(12,14.5f,12,16.5f,p);break;
                case RESUME:
                    Path s=new Path();
                    s.moveTo(6,3);s.lineTo(20,12);s.lineTo(6,21);p.setStyle(Paint.Style.FILL);
                    s.close();c.drawPath(s,p);break;
            }
            c.restore();
        }
    }

    static final class Glass extends Drawable {
        private final float density,radius;
        private final int fill;
        private final boolean solid;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect=new RectF();
        private Shader edge, sheen;
        Glass(Context context, float r,int color, boolean opaque) {
            density=d(context);radius=density*r;fill=color;solid=opaque;
        }
        @Override protected void onBoundsChange(Rect b) {
            rect.set(b);float h=Math.max(1,b.height());
            float half=Math.max(1f,.78f*density)*.5f;
            rect.inset(half,half);
            edge=new LinearGradient(0,h,Math.max(1,b.width()),0,
                    new int[]{0x58ffffff,0x16ffffff,0x45ffffff,0x16ffffff,0x4dffffff},
                    null,Shader.TileMode.CLAMP);
            sheen=new LinearGradient(0,0,0,h,new int[]{0x15ffffff,0x04ffffff,0x00ffffff,0x09ffffff},
                    new float[]{0,.15f,.75f,1},Shader.TileMode.CLAMP);
        }
        @Override public void draw(Canvas c) {
            p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(fill);
            c.drawRoundRect(rect,radius,radius,p);
            if(!solid){
                p.setColor(Color.WHITE);p.setShader(sheen);
                c.drawRoundRect(rect,radius,radius,p);
                p.setShader(edge);
            }else p.setColor(0xffa7b2bd);
            p.setStrokeWidth(Math.max(1f,density*.78f));p.setStyle(Paint.Style.STROKE);
            c.drawRoundRect(rect,radius,radius,p);
        }
        @Override public void setAlpha(int a){}
        @Override public void setColorFilter(ColorFilter f){}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }


    /** A local scale in stops. The central marker is the current reading. */
    static final class Scale extends View {
        double ev=NONE;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        Scale(Context c){super(c);dp=d(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void setValue(double x){if(Double.compare(x,ev)!=0){ev=x;invalidate();}}
        @Override protected void onDraw(Canvas c){
            float width=getWidth(),step=width/7.4f,center=width/2f;
            pen.setTextAlign(Paint.Align.CENTER);pen.setTextSize(Math.min(sp(getContext(),13),step*.32f));
            pen.setStrokeCap(Paint.Cap.ROUND);
            if(!valid(ev)){
                pen.setColor(0xff8191a1);
                pen.setTextSize(Math.min(sp(getContext(),14),getHeight()*.45f));
                c.drawText("等待读数",center,getHeight()*.62f,pen);return;
            }
            int n=(int)Math.floor(ev);
            for(int i=(n-4)*5;i<=(n+5)*5;i++){
                float x=center+(float)(i/5.0-ev)*step;
                if(x<0||x>width)continue;
                boolean major=i%5==0;
                pen.setColor(major?0xffbdc9d2:0xff8291a0);
                pen.setAlpha((int)(255*Math.min(1,Math.min(x,width-x)/(step*.6f))));
                pen.setStrokeWidth(dp*(major?1.4f:1));
                c.drawLine(x,dp*6,x,dp*(major?20:13),pen);
                if(major)c.drawText(Integer.toString(i/5),x,dp*37,pen);
            }
            pen.setColor(SUN);pen.setStrokeWidth(dp*2.5f);c.drawLine(center,dp*2,center,dp*22,pen);
        }
    }

    static final class CenterFrame extends View {
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        final Path corners=new Path();
        CenterFrame(Context c){
            super(c);dp=d(c);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,y=getHeight()/2f;
            float r=Math.min(getWidth(),getHeight())*FrameAverage.CENTER_FRACTION/2;
            pen.setStyle(Paint.Style.FILL);pen.setColor(0x23000000);
            c.drawRect(0,0,getWidth(),y-r,pen);c.drawRect(0,y+r,getWidth(),getHeight(),pen);
            c.drawRect(0,y-r,x-r,y+r,pen);c.drawRect(x+r,y-r,getWidth(),y+r,pen);
            c.translate(x,y);pen.setStyle(Paint.Style.STROKE);
            corners.rewind();corners.moveTo(-r,-.38f*r);corners.lineTo(-r,-r);corners.lineTo(-.38f*r,-r);
            pen.setStrokeWidth(.8f*dp);pen.setColor(0xafffffff);
            c.drawRect(-r,-r,r,r,pen);
            for(int i=0;i<4;i++){
                pen.setStrokeWidth(3.5f*dp);pen.setColor(0x92000000);c.drawPath(corners,pen);
                pen.setStrokeWidth(2*dp);pen.setColor(SUN);c.drawPath(corners,pen);
                c.rotate(90);
            }
        }
    }
}
