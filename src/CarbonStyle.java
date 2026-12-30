package app.carbon.rounds;

import android.webkit.WebView;
import java.io.*;
import java.util.Scanner;
import org.json.JSONObject;

final class CarbonStyle {
    private static String script;
    static String asset(WebView v,String file)throws IOException{
        try(Scanner sc=new Scanner(v.getContext().getAssets().open(file),"UTF-8")){
            return sc.useDelimiter("\\A").next();
        }
    }
    static void apply(WebView v,String url,boolean dark){
        apply(v,url,dark,null);
    }
    static void apply(WebView v,String url,boolean dark,Runnable ready){
        if(!Account.trusted(url) || !url.equals(v.getUrl()))return;
        try {
            if(script==null) {
                String css=asset(v,"flux.css")+"\n"+asset(v,"mobile.css");
                // Local bundled module is idempotent on commit-visible + finished.
                // Keep the existing trusted page check and callback contract.
                script=asset(v,"icons.js")+";\n"+asset(v,"theme.js")+"("+JSONObject.quote(css)+",";
            }
            String accent=Wake.palette(v.getContext()).key;
            v.evaluateJavascript(script+(dark?"'dark'":"'light'")+","+JSONObject.quote(accent)+")",ready==null?null:ignored->ready.run());
        }catch(IOException e){android.util.Log.w("CarbonRounds","Theme unavailable");if(ready!=null)ready.run();}
    }
}
