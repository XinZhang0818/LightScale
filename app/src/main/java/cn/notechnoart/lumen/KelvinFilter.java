package cn.notechnoart.lumen;

import java.util.Arrays;

/** Robust, short temporal window for an actual CCT reading in kelvin. */
final class KelvinFilter {
    private final double[] recent=new double[5], sorted=new double[5];
    private int used, next;

    void reset(){used=0;next=0;}

    static boolean valid(double value){
        // Discard sentinel codes and measurements outside the usable reporting range.
        return Double.isFinite(value) && value>=1000 && value<=20000;
    }
    double add(double value, boolean streaming){
        if(!valid(value)){ reset();return Double.NaN; }
        if(!streaming)return round(value);
        recent[next]=value;
        next=(next+1)%recent.length;
        used=Math.min(used+1,recent.length);
        if(used<3)return Double.NaN;
        System.arraycopy(recent,0,sorted,0,used);
        Arrays.sort(sorted,0,used);
        double median=(sorted[used/2]+sorted[(used-1)/2])/2;
        return round(median);
    }
    static double round(double value){return Math.round(value/50.0)*50.0;}
}
