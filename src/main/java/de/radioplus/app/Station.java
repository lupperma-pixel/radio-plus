package de.radioplus.app;

import org.json.JSONObject;
import java.net.URI;

final class Station {
    final String id,name,url,country,tags,codec,logo;
    final int bitrate;
    Station(String id,String name,String url,String country,String tags,String codec,int bitrate) {
        this(id,name,url,country,tags,codec,bitrate,"");
    }
    Station(String id,String name,String url,String country,String tags,String codec,int bitrate,String logo) {
        this.logo=isStream(logo)?logo:"";this.id=id;this.name=name;this.url=url;this.country=country;this.tags=tags;this.codec=codec;this.bitrate=Math.max(0,bitrate);
    }
    static Station read(JSONObject o) {
        String url=o.optString("url_resolved",o.optString("url","")).trim();
        if(!isStream(url)) url=o.optString("url","").trim();
        return new Station(o.optString("stationuuid",url),o.optString("name","").trim(),url,o.optString("country",""),o.optString("tags",""),o.optString("codec",""),o.optInt("bitrate",0),o.optString("favicon",""));
    }
    static boolean isStream(String url) {
        try { URI u=new URI(url); return ("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme())) && u.getHost()!=null && u.getUserInfo()==null; }
        catch(Exception e){return false;}
    }
    JSONObject json() {
        JSONObject o=new JSONObject();
        try {o.put("stationuuid",id).put("name",name).put("url",url).put("country",country).put("tags",tags).put("codec",codec).put("bitrate",bitrate).put("favicon",logo);}catch(Exception ignored){}
        return o;
    }
    boolean same(Station s){return s!=null && (id.equals(s.id)||url.equals(s.url));}
}
