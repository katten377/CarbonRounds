package app.carbon.rounds;

/** Shared CarbonCode/CarbonClock semantic palette. No Android dependency. */
final class CarbonPalette {
    static final String[] KEYS={"amber","mist","steel","brick","mint"};
    static final String[] LABELS={"Янтарь","Аметист","Сталь","Кирпичный","Мята"};
    final boolean dark;
    final String key;
    final int canvas,paper,deep,raised,hover,stroke,text,quiet,accent,action,selected,positive,negative;
    final int negativeSurface;
    private CarbonPalette(boolean dark,String key) {
        this.dark=dark; this.key=key;
        canvas=dark?0xff101113:0xffeeefed;
        paper=dark?0xff191b1e:0xfffbfbfa;
        deep=dark?0xff151619:0xfff2f3f0;
        raised=dark?0xff202328:0xffe8eae6;
        hover=dark?0xff25282c:0xffe1e4df;
        stroke=dark?0xff303338:0xffcbd0cb;
        text=dark?0xffd8dade:0xff232729;
        quiet=dark?0xffb6bbc3:0xff545e62;
        positive=dark?0xffa2e8b3:0xff296143;
        negative=dark?0xffffa5a1:0xffa43038;
        switch(key) {
            case "mist": accent=dark?0xffb89ae7:0xff644e7a; selected=dark?0xff3a2a4d:0xffebe4f0; break;
            case "steel": accent=dark?0xff8dbce9:0xff315c7e; selected=dark?0xff23364a:0xffe1ebf3; break;
            case "brick": accent=dark?0xfff0a08d:0xff8d3f37; selected=dark?0xff422b2a:0xfff1dfdb; break;
            case "mint": accent=dark?0xff9ad5cc:0xff28665e; selected=dark?0xff243b38:0xffdcece8; break;
            default: accent=dark?0xfff5e44c:0xff74561d; selected=dark?0xff35331e:0xffeee6d4; break;
        }
        action=dark && "amber".equals(key)?0xffe0d45d:accent;
        negativeSurface=dark?0xff351c20:0xffffe6e5;
    }
    static int index(String key) {
        for(int i=0;i<KEYS.length;i++) if(KEYS[i].equals(key))return i;
        return 0;
    }
    static CarbonPalette of(boolean dark,String key){return new CarbonPalette(dark,KEYS[index(key)]);}
}
