package de.radioplus.app;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class RadioDirectory {
    static final String[] HOSTS={"de1.api.radio-browser.info","fi1.api.radio-browser.info","all.api.radio-browser.info"};
    private static volatile List<String> discovered;
    private static List<String> hosts(){
        if(discovered!=null)return discovered;
        ArrayList<String> servers=new ArrayList<>();
        HttpURLConnection c=null;
        try{
            c=(HttpURLConnection)new URL("https://all.api.radio-browser.info/json/servers").openConnection();
            c.setConnectTimeout(3500);c.setReadTimeout(3500);c.setRequestProperty("User-Agent","RadioPlus/1.1");
            JSONArray list=new JSONArray(read(c.getInputStream(),100_000));
            for(int i=0;i<list.length();i++){
                String name=list.getJSONObject(i).optString("name","");
                if(name.matches("[a-zA-Z0-9-]+\\.api\\.radio-browser\\.info"))servers.add(name);
            }
        }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
        Collections.shuffle(servers);
        for(String h:HOSTS)if(!servers.contains(h))servers.add(h);
        discovered=servers;return servers;
    }
    static String encode(String v) throws Exception {return URLEncoder.encode(v,"UTF-8");}
    static String read(InputStream is,int limit) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
        while((n=is.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Antwort zu groß");out.write(b,0,n);}
        return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
    static List<Station> search(String name,String country,String genre,int offset,boolean lowBitrate) throws Exception {
        String query="/json/stations/search?hidebroken=true&order=votes&reverse=true&limit=80&offset="+offset+"&name="+encode(name);
        if(!country.isEmpty())query+="&countrycode="+encode(country);
        if(!genre.isEmpty())query+="&tag="+encode(genre);
        if(lowBitrate)query+="&bitrateMin=1&bitrateMax=96";
        Exception last=null;
        for(String host:hosts()){
            HttpURLConnection c=null;
            try {
                c=(HttpURLConnection)new URL("https://"+host+query).openConnection();
                c.setConnectTimeout(6000);c.setReadTimeout(7000);c.setRequestProperty("User-Agent","RadioPlus/1.1");c.setRequestProperty("Accept","application/json");
                if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
                JSONArray a=new JSONArray(read(c.getInputStream(),4_000_000));
                ArrayList<Station> out=new ArrayList<>();Set<String> seen=new HashSet<>();
                for(int i=0;i<a.length();i++){Station s=Station.read(a.getJSONObject(i));if(!s.name.isEmpty()&&Station.isStream(s.url)&&(!lowBitrate||(s.bitrate>0&&s.bitrate<=96))&&seen.add(s.id))out.add(s);}
                return out;
            }catch(Exception e){last=e;}finally{if(c!=null)c.disconnect();}
        }
        throw new IOException("Senderdatenbank momentan nicht erreichbar",last);
    }
    static String currentTitle(String url) throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(4500);c.setReadTimeout(5000);c.setRequestProperty("Icy-MetaData","1");c.setRequestProperty("User-Agent","RadioPlus/1.1");
        try{
            int interval=0;
            try{interval=Integer.parseInt(c.getHeaderField("icy-metaint"));}catch(Exception ignored){}
            if(interval<=0||interval>1_048_576)return "";
            try(InputStream in=c.getInputStream()){
                byte[] b=new byte[4096];long deadline=System.currentTimeMillis()+9000;
                for(int block=0;block<2;block++){
                    int left=interval;
                    while(left>0){if(System.currentTimeMillis()>deadline)return "";int n=in.read(b,0,Math.min(left,b.length));if(n<0)return "";left-=n;}
                    int len=in.read();if(len<0)return "";len*=16;
                    ByteArrayOutputStream meta=new ByteArrayOutputStream();
                    while(len>0){int n=in.read(b,0,Math.min(len,b.length));if(n<0)return "";meta.write(b,0,n);len-=n;}
                    String s=new String(meta.toByteArray(),StandardCharsets.UTF_8);
                    if(s.contains("\uFFFD"))s=new String(meta.toByteArray(),StandardCharsets.ISO_8859_1);
                    int start=s.indexOf("StreamTitle='");
                    if(start>=0){start+=13;int end=s.indexOf("';",start);if(end<0)end=s.indexOf("'",start);if(end>start)return s.substring(start,end).trim().replaceAll("[\\p{Cntrl}]","");}
                }
            }
            return "";
        }finally{c.disconnect();}
    }
}
