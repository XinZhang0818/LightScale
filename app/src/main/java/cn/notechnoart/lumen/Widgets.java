package cn.notechnoart.lumen;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

import static android.view.ViewGroup.LayoutParams.*;
import static cn.notechnoart.lumen.MeterArt.*;

final class Widgets {
    final Activity a;
    boolean opaque;
    Widgets(Activity a) { this.a=a; }
    int dp(float v){return Math.round(v*d(a));}
    int height(int n){return n<0?n:dp(n);}
    boolean flat(){return opaque || (android.os.Build.VERSION.SDK_INT>=34 &&
            a.getSystemService(android.app.UiModeManager.class).getContrast() > .5f);}
    LinearLayout group(boolean horizontal) {
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        l.setGravity(horizontal?Gravity.CENTER_VERTICAL:Gravity.CENTER_HORIZONTAL);
        return l;
    }
    void pad(View v,int h,int vert){v.setPadding(dp(h),dp(vert),dp(h),dp(vert));}
    void add(LinearLayout l,View child,int width,int h,float weight,int margin){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(height(width),height(h),weight);
        if(l.getOrientation()==LinearLayout.VERTICAL) lp.topMargin=dp(margin);else lp.leftMargin=dp(margin);
        l.addView(child,lp);
    }
    void add(LinearLayout l,View child,int h,int gap){add(l,child,MATCH_PARENT,h,0,gap);}
    void space(LinearLayout l,int h) {add(l,new Space(a),h,0);}
    void layer(FrameLayout l,View child,int width,int h,int gravity,int y){
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(height(width),height(h),gravity);
        lp.topMargin=dp(Math.max(0,y));lp.bottomMargin=dp(Math.max(0,-y));
        l.addView(child,lp);
    }
    TextView text(String value,int size,int color,boolean medium){
        TextView t=new TextView(a);t.setTextSize(size); t.setTextColor(color);t.setText(value);
        t.setIncludeFontPadding(false);t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setTypeface(Typeface.create(medium?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setFontFeatureSettings("tnum");t.setLineSpacing(0,1.12f);return t;
    }
    void fit(TextView t,int min,int max){
        t.setSingleLine(true);t.setHorizontallyScrolling(false);
        t.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    GradientDrawable shape(int color,float r){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;
    }
    Drawable interactive(Drawable base,float r,boolean light){
        GradientDrawable ring=shape(light?SUN:0xff26303b,r);
        ring.setStroke(dp(2),light?0xff865101:SUN);
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},ring);
        states.addState(new int[]{android.R.attr.state_hovered},shape(light?0xffffdd97:0xff394450,r));
        states.addState(new int[]{},base);
        return new RippleDrawable(ColorStateList.valueOf(light?0x3c000000:0x35ffffff),states,shape(Color.WHITE,r));
    }
    Glass glass(float r){return new Glass(a,r,flat()?0xff222c37:0xbf222c37,flat());}
    void icon(TextView t,int id,int color,int size){
        t.setCompoundDrawablesRelative(id==0?null:new Mark(a,id,color,size),null,null,null);
        t.setCompoundDrawablePadding(dp(7));
    }
    Button button(String label,int id,boolean primary,View.OnClickListener callback) {
        Button b=new Button(a,null,android.R.attr.borderlessButtonStyle);
        b.setMinHeight(0);b.setMinWidth(0);b.setMinimumHeight(0);b.setMinimumWidth(0);
        b.setStateListAnimator(null);b.setAllCaps(false);b.setIncludeFontPadding(false);
        b.setText(label);b.setTextColor(primary?INK:TEXT);b.setTextSize(16);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setGravity(Gravity.CENTER);
        b.setBackground(interactive(primary?shape(SUN,48):glass(48),48,primary));pad(b,9,2);
        b.setOnClickListener(callback);b.setSingleLine(true);
        if(id!=0){
            icon(b,id,primary?INK:TEXT,20);
            b.addOnLayoutChangeListener((v,x,y,r,bt,ox,oy,or,ob)->align(b));
            b.setTextSize(16);
        }
        return b;
    }
    void align(Button b){
        int start=Math.max(dp(4),Math.round((b.getWidth()-b.getPaint().measureText(b.getText().toString())
                -dp(27))/2));
        if (Math.abs(start-b.getPaddingLeft())>1) b.setPadding(start,0,Math.max(0,start-dp(3)),0);
    }
}
