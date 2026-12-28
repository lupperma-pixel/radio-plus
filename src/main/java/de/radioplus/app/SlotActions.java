package de.radioplus.app;

import java.util.Collections;
import java.util.List;

final class SlotActions {
    private SlotActions(){}
    static <T> int move(List<T> slots,int selected,int from,int to){
        if(from<0||to<0||from>=slots.size()||to>=slots.size()||slots.get(from)==null||from==to)return selected;
        Collections.swap(slots,from,to);
        return selected==from?to:selected==to?from:selected;
    }
    static <T> int delete(List<T> slots,int selected,int index){
        if(index<0||index>=slots.size()||slots.get(index)==null)return selected;
        slots.set(index,null);
        while(slots.size()>6&&slots.get(slots.size()-1)==null&&slots.get(slots.size()-2)==null){
            slots.remove(slots.size()-1);slots.remove(slots.size()-1);
        }
        return selected==index?-1:selected;
    }
}
