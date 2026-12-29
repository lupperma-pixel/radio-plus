package de.radioplus.app;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Arrays;

public class SpotifyPlaylistTest{
    static final String A="0123456789ABCDEFGHIJKL",B="ZYXWVUTSRQPONMLKJIHGFE";
    static void expect(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    public static void main(String[] args){
        String key=SpotifyPlaylist.PREFIX+A,key2=SpotifyPlaylist.PREFIX+B;
        expect(key.equals(SpotifyPlaylist.parse("https://open.spotify.com/playlist/"+A+"?si=privateShareToken")),"share link and strip tracking query");
        expect(key.equals(SpotifyPlaylist.parse(" https://open.spotify.com/intl-de/playlist/"+A+"/ ")),"localized link");
        expect(key.equals(SpotifyPlaylist.parse(key)),"public Spotify URI");
        expect(SpotifyPlaylist.web(key).equals("https://open.spotify.com/playlist/"+A),"canonical URL");
        for(String invalid:new String[]{"https://open.spotify.com.evil.example/playlist/"+A,
                "https://evil.example/playlist/"+A,"https://open.spotify.com@evil.example/playlist/"+A,
                "https://open.spotify.com/track/"+A,"http://open.spotify.com/playlist/"+A,
                "https://open.spotify.com:123/playlist/"+A,key+":play","spotify:track:"+A,
                "https://open.spotify.com/playlist/short","file:///playlist/"+A}){
            expect(SpotifyPlaylist.parse(invalid)==null,"reject invalid input "+invalid);
        }
        expect(SpotifyPlaylist.name(" Road\nTrip ").equals("Road Trip"),"safe label");
        ArrayList<Station> slots=new ArrayList<>();slots.add(CarFavoritesTest.station(1));slots.add(CarFavoritesTest.station(2));
        ArrayList<String> car=new ArrayList<>(Arrays.asList("id1",key,"id2",key2));
        HashSet<String> names=new HashSet<>(Arrays.asList(key,key2));
        CarFavorites.reconcile(car,slots,names);
        expect(car.equals(Arrays.asList("id1",key,"id2",key2)),"mixed favorite order preserved");
        CarFavorites.move(car,3,0);
        expect(car.get(0).equals(key2),"playlist can occupy any slot");
        slots.remove(0);CarFavorites.reconcile(car,slots,names);
        expect(car.equals(Arrays.asList(key2,key,"id2")),"radio deletion does not delete playlists");
        names.remove(key);CarFavorites.reconcile(car,slots,names);
        expect(car.equals(Arrays.asList(key2,"id2")),"remove orphan playlist");
        expect(!CarFavorites.add(car,key2),"no duplicate playlist");
        for(int i=0;i<6;i++)expect(CarFavorites.add(car,"other"+i),"fill remaining slots");
        expect(!CarFavorites.add(car,key),"eight mixed tiles maximum");
        System.out.println("PASS: public playlist URL validation, mixed ordering, radio independence, eight-slot cap");
    }
}
