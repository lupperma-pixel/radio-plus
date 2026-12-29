package de.radioplus.app;

import java.util.Collections;
import java.util.ArrayList;
import java.util.List;

final class SlotActions {
    private SlotActions(){}
    static <T> int move(List<T> slots,int selected,int from,int to){
        if(from<0||to<0||from>=slots.size()||to>=slots.size()||slots.get(from)==null||from==to)return selected;
        Collections.swap(slots,from,to);
        return selected==from?to:selected==to?from:selected;
    }
    // A minimum of six slots; once filled, show only occupied slots.
    static <T> int normalize(List<T> slots,int selected){
        int count=0;for(T value:slots)if(value!=null)count++;
        if(count>=6||slots.size()>6){
            ArrayList<T> compact=new ArrayList<>();int next=-1;
            for(int i=0;i<slots.size();i++)if(slots.get(i)!=null){
                if(i==selected)next=compact.size();compact.add(slots.get(i));
            }
            slots.clear();slots.addAll(compact);selected=next;
        }
        while(slots.size()<6)slots.add(null);
        return selected;
    }
    static <T> int delete(List<T> slots,int selected,int index){
        if(index<0||index>=slots.size()||slots.get(index)==null)return selected;
        slots.set(index,null);
        return normalize(slots,selected==index?-1:selected);
    }
}
