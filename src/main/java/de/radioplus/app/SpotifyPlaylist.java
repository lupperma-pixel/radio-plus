package de.radioplus.app;

import java.net.URI;

/** Only public playlist addresses; never resolves streams, credentials or arbitrary URLs. */
final class SpotifyPlaylist {
    static final String PREFIX="spotify:playlist:";
    static final String PACKAGE="com.spotify.music";
    private SpotifyPlaylist(){}
    static boolean isKey(String key){
        return key!=null&&key.startsWith(PREFIX)&&key.substring(PREFIX.length()).matches("[A-Za-z0-9]{22}");
    }
    static String parse(String value){
        if(value==null)return null;
        String link=value.trim();
        if(isKey(link))return link;
        try{
            URI uri=new URI(link);
            if(!"https".equalsIgnoreCase(uri.getScheme())||!"open.spotify.com".equalsIgnoreCase(uri.getHost())||
               uri.getUserInfo()!=null||(uri.getPort()!=-1&&uri.getPort()!=443))return null;
            String path=uri.getRawPath();
            if(path==null||!path.matches("/(?:intl-[a-zA-Z-]+/)?playlist/[A-Za-z0-9]{22}/?"))return null;
            String[] parts=path.split("/");
            return PREFIX+parts[parts.length-1];
        }catch(Exception e){return null;}
    }
    static String web(String key){
        if(!isKey(key))throw new IllegalArgumentException("Invalid playlist");
        return "https://open.spotify.com/playlist/"+key.substring(PREFIX.length());
    }
    static String name(String value){
        if(value==null)return "";
        String clean=value.replaceAll("[\\p{Cntrl}]"," ").trim();
        return clean.length()<=80?clean:clean.substring(0,80).trim();
    }
}
