package de.radioplus.app;
import java.util.ArrayList;

public class CarFavoritesTest{
    static Station station(int i){return new Station("id"+i,"Station "+i,"https://example.org/"+i,"","","",96);}
    static void expect(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    public static void main(String[] args){
        ArrayList<Station> slots=new ArrayList<>();
        slots.add(null);for(int i=1;i<=12;i++)slots.add(station(i));
        ArrayList<String> ids=CarFavorites.initial(slots);
        expect(ids.size()==8&&ids.get(0).equals("id1")&&ids.get(7).equals("id8"),"migrate first eight occupied slots");
        expect(!CarFavorites.add(ids,"id9"),"eight max");
        expect(CarFavorites.move(ids,7,0)&&ids.get(0).equals("id8"),"independent order");
        SlotActions.move(slots,-1,8,2);
        expect(CarFavorites.indexOf(slots,ids.get(0))==2&&ids.get(0).equals("id8"),"radio reorder doesn't change car order");
        ids.remove("id3");expect(CarFavorites.add(ids,"id9")&&!CarFavorites.add(ids,"id9"),"replace and no duplicates");
        slots.remove(CarFavorites.indexOf(slots,"id5"));CarFavorites.reconcile(ids,slots);
        expect(!ids.contains("id5")&&ids.size()==7,"remove deleted radio from car list");
        expect(CarFavorites.columns(8,false)==2&&CarFavorites.columns(8,true)==4&&CarFavorites.columns(6,true)==3,"responsive layout");
        ids.clear();CarFavorites.reconcile(ids,slots);expect(ids.isEmpty(),"explicit empty selection stays empty");
        System.out.println("PASS: car migration, cap, order, stable identity, deletion, layout and empty selection");
    }
}
