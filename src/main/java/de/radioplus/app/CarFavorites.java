package de.radioplus.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Collections;

/** Ordered, independently configured selection of stations from the radio library. */
final class CarFavorites {
    static final int LIMIT=8;
    private CarFavorites(){}
    static ArrayList<String> initial(List<Station> slots){
        ArrayList<String> result=new ArrayList<>();
        for(Station s:slots)if(s!=null)add(result,s.id);
        return result;
    }
    static boolean add(List<String> ids,String id){
        if(id==null||id.isEmpty()||ids.size()>=LIMIT||ids.contains(id))return false;
        return ids.add(id);
    }
    static int indexOf(List<Station> slots,String id){
        for(int i=0;i<slots.size();i++){Station s=slots.get(i);if(s!=null&&s.id.equals(id))return i;}
        return -1;
    }
    static void reconcile(List<String> ids,List<Station> slots){
        reconcile(ids,slots,Collections.emptySet());
    }
    static void reconcile(List<String> ids,List<Station> slots,Set<String> playlists){
        ArrayList<String> clean=new ArrayList<>();
        for(String id:ids)if(indexOf(slots,id)>=0||(SpotifyPlaylist.isKey(id)&&playlists.contains(id)))add(clean,id);
        ids.clear();ids.addAll(clean);
    }
    static boolean move(List<String> ids,int from,int to){
        if(from<0||to<0||from>=ids.size()||to>=ids.size()||from==to)return false;
        String id=ids.remove(from);ids.add(to,id);return true;
    }
    static int columns(int count,boolean landscape){
        if(count<=1)return 1;
        if(!landscape)return 2;
        return count<=4?2:count<=6?3:4;
    }
}
