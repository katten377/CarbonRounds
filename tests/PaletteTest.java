package app.carbon.rounds;

public final class PaletteTest {
    static double luminance(int color){
        double[] rgb=new double[3];
        for(int i=0;i<3;i++){
            double channel=((color>>(16-i*8))&255)/255.0;
            rgb[i]=channel<=0.04045?channel/12.92:Math.pow((channel+0.055)/1.055,2.4);
        }
        return 0.2126*rgb[0]+0.7152*rgb[1]+0.0722*rgb[2];
    }
    static double contrast(int a,int b){
        double x=luminance(a),y=luminance(b);
        return (Math.max(x,y)+0.05)/(Math.min(x,y)+0.05);
    }
    public static void main(String[] args){
        int[] dark={0xfff5e44c,0xffb89ae7,0xff8dbce9,0xfff0a08d,0xff9ad5cc};
        int[] light={0xff74561d,0xff644e7a,0xff315c7e,0xff8d3f37,0xff28665e};
        int checked=0;
        for(boolean mode:new boolean[]{false,true}){
            for(int i=0;i<CarbonPalette.KEYS.length;i++){
                CarbonPalette p=CarbonPalette.of(mode,CarbonPalette.KEYS[i]);
                assert p.accent==(mode?dark[i]:light[i]);
                assert contrast(p.text,p.canvas)>=4.5;
                assert contrast(p.text,p.paper)>=4.5;
                assert contrast(p.quiet,p.paper)>=4.5;
                assert contrast(p.accent,p.selected)>=4.5;
                assert contrast(p.negative,p.negativeSurface)>=4.5;
                checked++;
            }
        }
        assert CarbonPalette.of(true,"malformed").key.equals("amber");
        assert CarbonPalette.of(false,null).key.equals("amber");
        assert CarbonPalette.of(true,"amber").action==0xffe0d45d;
        System.out.println("PASS "+checked+" exact theme/accent palettes with contrast and fallback");
    }
}
