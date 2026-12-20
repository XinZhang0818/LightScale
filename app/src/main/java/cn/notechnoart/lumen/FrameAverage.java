package cn.notechnoart.lumen;

import android.graphics.Rect;
import android.media.Image;
import java.nio.ByteBuffer;

/**
 * Estimates full-frame log-average or centre arithmetic-mean luminance
 * relative to 18% grey. Android's default
 * YUV conversion is full-range JFIF with sRGB RGB values. ISP tone mapping,
 * clipping, lens transmission and the camera's effective ISO remain sources
 * of uncertainty. Only the current camera worker thread touches this class.
 */
final class FrameAverage {
    static final float CENTER_FRACTION = .20f;
    private static final double[] LINEAR=new double[256];
    private static final double MID=0.18;
    private static String last="";
    static {
        for(int i=0;i<=255;i++) {
            double v=i/255.0;
            LINEAR[i]=v<=.04045 ? v/12.92 : Math.pow((v+.055)/1.055,2.4);
        }
    }
    static String warning(){return last;}
    static double correction(Image image) {
        return correction(image, false);
    }
    static double correction(Image image, boolean centerNit) {
        last="";
        Rect r=image.getCropRect();
        Image.Plane[] p=image.getPlanes();
        if(p.length<3)return Double.NaN;
        return measure(centerNit,r.left,r.top,r.width(),r.height(),
                p[0].getBuffer(),p[0].getRowStride(),p[0].getPixelStride(),
                p[1].getBuffer(),p[1].getRowStride(),p[1].getPixelStride(),
                p[2].getBuffer(),p[2].getRowStride(),p[2].getPixelStride());
    }
    private static double linear(double c){
        return LINEAR[Math.max(0,Math.min(255,(int)(c+.5)))];
    }
    static double sample(int left,int top,int w,int h,ByteBuffer y,int ys,int yp,
                         ByteBuffer u,int us,int up,ByteBuffer v,int vs,int vp){
        return measure(false,left,top,w,h,y,ys,yp,u,us,up,v,vs,vp);
    }
    static double sampleCenter(int left,int top,int w,int h,ByteBuffer y,int ys,int yp,
                               ByteBuffer u,int us,int up,ByteBuffer v,int vs,int vp){
        return measure(true,left,top,w,h,y,ys,yp,u,us,up,v,vs,vp);
    }
    private static double measure(boolean centerNit,int left,int top,int w,int h,
                                  ByteBuffer y,int ys,int yp,ByteBuffer u,int us,int up,
                                  ByteBuffer v,int vs,int vp){
        last="";
        if(w<1 || h<1)return Double.NaN;
        // In nit mode every pixel inside the square contributes equally.
        // For exposure mode retain the full-frame equal-area sample grid.
        if(centerNit) {
            int side=Math.max(1,Math.round(Math.min(w,h)*CENTER_FRACTION));
            left+=(w-side)/2;
            top+=(h-side)/2;
            w=h=side;
        }
        int cols=centerNit?w:Math.min(128,w),rows=centerNit?h:Math.min(96,h);
        int dark=0,bright=0;
        double sum=0;
        for(int j=0;j<rows;j++){
            int yy=top+(2*j+1)*h/(2*rows);
            int ry=y.position()+ys*yy,ru=u.position()+us*(yy/2),rv=v.position()+vs*(yy/2);
            for(int i=0;i<cols;i++){
                int x=left+(2*i+1)*w/(2*cols);
                double code=y.get(ry+yp*x)&255;
                int cb=(u.get(ru+up*(x/2))&255)-128;
                int cr=(v.get(rv+vp*(x/2))&255)-128;
                double red=linear(code+1.402*cr);
                double green=linear(code-.344136*cb-.714136*cr);
                double blue=linear(code+1.772*cb);
                double l=.2126*red+.7152*green+.0722*blue;
                if(code<=4)dark++;
                if(code>=251)bright++;
                // Only the full-frame logarithmic mean needs a per-pixel floor.
                sum+=centerNit?l:Math.log(Math.max(l,.001));
            }
        }
        int count=rows*cols;
        if(dark>count*.12 && bright>count*.06)last="明暗反差过大，读数仅供参考";
        else if(dark>count*.12)last="暗部细节丢失，读数仅供参考";
        else if(bright>count*.06)last="高光溢出，读数仅供参考";
        if(centerNit && sum<=0)return Double.NaN;
        double logMean=centerNit?Math.log(sum/count):sum/count;
        return (logMean-Math.log(MID))/Math.log(2);
    }
}
