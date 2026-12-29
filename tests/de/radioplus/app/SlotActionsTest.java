package de.radioplus.app;

import java.util.ArrayList;
import java.util.Arrays;

public class SlotActionsTest{
    static void expect(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    public static void main(String[] args){
        ArrayList<String> a=new ArrayList<>(Arrays.asList("A","B",null,null,null,null));
        int selected=SlotActions.move(a,0,0,2);
        expect(selected==2&&a.get(0)==null&&"A".equals(a.get(2)),"move selected to empty");
        selected=SlotActions.move(a,2,1,2);
        expect(selected==1&&"A".equals(a.get(1))&&"B".equals(a.get(2)),"swap preserving playing station");
        selected=SlotActions.delete(a,selected,2);
        expect(selected==1&&a.get(2)==null,"delete inactive");
        selected=SlotActions.delete(a,selected,1);
        expect(selected==-1&&a.get(1)==null&&a.size()==6,"delete active");
        a.add("C");a.add(null);
        selected=SlotActions.delete(a,6,6);
        expect(selected==-1&&a.size()==6,"trim extra empty row");
        expect(SlotActions.move(a,-1,0,5)==-1&&a.size()==6,"empty slot cannot drag");
        ArrayList<String> many=new ArrayList<>(Arrays.asList("A",null,"B","C","D","E","F",null,"G",null));
        selected=SlotActions.normalize(many,8);
        expect(many.equals(Arrays.asList("A","B","C","D","E","F","G"))&&selected==6,"compact old sparse slots and retain selected");
        selected=SlotActions.delete(many,selected,2);
        expect(many.size()==6&&!many.contains(null)&&selected==5,"six filled slots, no blanks");
        selected=SlotActions.delete(many,selected,0);
        expect(many.size()==6&&many.get(0)==null&&selected==5,"five favorites restore one blank");
        System.out.println("PASS: move, swap, active station preservation, deletion, empty row cleanup");
        CarFavoritesTest.main(args);
        SpotifyPlaylistTest.main(args);
    }
}
