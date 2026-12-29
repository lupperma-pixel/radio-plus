package de.radioplus.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import org.json.JSONArray;

final class StationLogo {
    private static final int LIMIT=512*1024;
    static Bitmap load(Context context,Station s){
        try {
            File dir=new File(context.getCacheDir(),"station-logos");dir.mkdirs();
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(s.id.getBytes("UTF-8"));
            StringBuilder name=new StringBuilder();for(byte b:digest)name.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            File cached=new File(dir,name+".png");
            if(cached.isFile()){
                Bitmap bitmap=BitmapFactory.decodeFile(cached.getPath());
                if(bitmap!=null)return bitmap;cached.delete();
            }
            String url=s.logo;
            if(url.isEmpty()&&s.id.matches("[a-fA-F0-9-]{36}")) {
                for(String host:RadioDirectory.HOSTS){
                    try{
                        byte[] bytes=download("https://"+host+"/json/stations/byuuid/"+s.id,128*1024);
                        JSONArray a=new JSONArray(new String(bytes,"UTF-8"));
                        if(a.length()>0)url=a.getJSONObject(0).optString("favicon","");
                        break;
                    }catch(Exception ignored){}
                }
            }
            if(!Station.isStream(url))return null;
            byte[] data=download(url,LIMIT);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0||opts.outWidth>8192||opts.outHeight>8192)return null;
            opts.inJustDecodeBounds=false;opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>384)opts.inSampleSize*=2;
            Bitmap bitmap=BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(bitmap!=null){
                try(FileOutputStream file=new FileOutputStream(cached)){bitmap.compress(Bitmap.CompressFormat.PNG,100,file);}catch(IOException ignored){}
            }
            return bitmap;
        }catch(Exception ignored){return null;}
    }
    private static byte[] download(String url,int limit)throws IOException{
        if(!Station.isStream(url))throw new IOException("Ungültige Adresse");
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(3000);c.setRequestProperty("User-Agent","RadioPlus/1.2");c.setInstanceFollowRedirects(true);
        try{
            if(c.getResponseCode()!=200||c.getContentLength()>limit)throw new IOException("Logo nicht verfügbar");
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];int n;long deadline=System.nanoTime()+5_000_000_000L;
                while((n=in.read(buffer))!=-1){if(out.size()+n>limit||System.nanoTime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("Logo zu groß oder Zeitlimit");out.write(buffer,0,n);}return out.toByteArray();
            }
        }finally{c.disconnect();}
    }
}
