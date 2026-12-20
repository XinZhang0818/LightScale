package cn.notechnoart.lumen;

/** Run on a JDK without a device. Measurements here are controlled test inputs. */
public final class CheckKelvin {
    static int count;
    static void check(boolean pass){
        if(!pass)throw new AssertionError("CCT check "+(count+1));
        count++;
    }
    public static void main(String[] args){
        KelvinFilter f=new KelvinFilter();
        for(double x:new double[]{0,-1,999,20001,Double.NaN,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY})
            check(Double.isNaN(f.add(x,false)));
        check(f.add(1000,false)==1000);
        check(f.add(20000,false)==20000);
        check(f.add(5518,false)==5500);
        check(f.add(5525,false)==5550);
        check(Double.isNaN(f.add(5500,true)));
        check(Double.isNaN(f.add(5518,true)));
        check(f.add(11800,true)==5500);
        check(f.add(5496,true)==5500);
        check(f.add(5505,true)==5500);
        check(f.add(3000,true)==5500);
        check(f.add(3000,true)==5500);
        check(f.add(3000,true)==3000);
        check(Double.isNaN(f.add(0,true)));
        check(Double.isNaN(f.add(4200,true)));
        check(Double.isNaN(f.add(4200,true)));
        check(f.add(4200,true)==4200);
        f.reset();
        check(Double.isNaN(f.add(4000,true)));
        System.out.println("PASS: "+count+" CCT checks");
    }
}
