package cn.notechnoart.lumen;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.function.IntBinaryOperator;

public final class CheckFrameAverage {
    static final int width=960, height=720;
    static int passed;
    static double make(IntBinaryOperator luma, int chromaStep){
        return make(luma,chromaStep,false);
    }
    static double make(IntBinaryOperator luma,int chromaStep,boolean center){
        int yStride=width+32, cStride=width/2*chromaStep+16;
        byte[] y=new byte[height*yStride];
        byte[] uv=new byte[height/2*cStride];
        Arrays.fill(uv,(byte)128);
        for(int r=0;r<height;r++)for(int c=0;c<width;c++)
            y[r*yStride+c]=(byte)luma.applyAsInt(c,r);
        if(center)return FrameAverage.sampleCenter(0,0,width,height,ByteBuffer.wrap(y),yStride,1,
                ByteBuffer.wrap(uv),cStride,chromaStep,ByteBuffer.wrap(uv),cStride,chromaStep);
        return FrameAverage.sample(0,0,width,height,ByteBuffer.wrap(y),yStride,1,
                ByteBuffer.wrap(uv),cStride,chromaStep,ByteBuffer.wrap(uv),cStride,chromaStep);
    }
    static void check(String label,double v,double target,double e){
        if(!Double.isFinite(v)||Math.abs(v-target)>e)throw new AssertionError(label+"  "+v+" / "+target);
        passed++;System.out.println(label+"    "+v);
    }
    public static void main(String[] args){
        double grey=make((x,y)->118,1);
        check("sRGB grey 118 vs 18%",grey,0,.02);
        double dark=make((x,y)->50,2),bright=make((x,y)->200,2);
        check("dark left + bright right",make((x,y)->x<480?50:200,2),(dark+bright)/2,1e-9);
        check("bright top + dark bottom",make((x,y)->y<360?200:50,2),(dark+bright)/2,1e-9);
        double center=make((x,y)->x>=240&&x<720&&y>=180&&y<540?200:50,2);
        double corner=make((x,y)->x<480&&y<360?200:50,1);
        check("center 25%",center,.25*bright+.75*dark,1e-9);
        check("corner 25%",corner,center,1e-9);
        check("right edge 12.5%",make((x,y)->x>=840?200:50,2),.125*bright+.875*dark,1e-9);
        check("2x light",make((x,y)->162,1)-grey,1,.02);
        check("black floor",make((x,y)->0,1),Math.log(.001/.18)/Math.log(2),1e-9);
        if(FrameAverage.warning().isEmpty())throw new AssertionError("no black warning");
        check("white",make((x,y)->255,2),Math.log(1/.18)/Math.log(2),1e-9);
        if(FrameAverage.warning().isEmpty())throw new AssertionError("no white warning");
        check("reset",make((x,y)->118,2),grey,1e-9);
        if(!FrameAverage.warning().isEmpty())throw new AssertionError("warning persisted");
        check("center 144x144, black surround",make((x,y)->x>=408&&x<552&&y>=288&&y<432?118:0,1,true),grey,1e-9);
        check("center 144x144, white surround",make((x,y)->x>=408&&x<552&&y>=288&&y<432?118:255,2,true),grey,1e-9);
        check("linear mean of white and black",make((x,y)->x>=480?0:255,2,true),Math.log(.5/.18)/Math.log(2),1e-9);
        if(!Double.isNaN(make((x,y)->x>=408&&x<552&&y>=288&&y<432?0:255,1,true)))throw new AssertionError("black ROI");
        passed++;
        System.out.println("PASS: "+passed+" numeric frame tests and 3 clipping checks");
    }
}
