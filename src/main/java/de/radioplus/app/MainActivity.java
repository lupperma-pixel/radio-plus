package de.radioplus.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;
import org.json.*;

public class MainActivity extends Activity {
    private int bg,fg,muted,tile,line,accent=0xffde6d32;
    private LinearLayout root,home,results;
    private TextView stationName,trackName,deviceName,status,searchStatus;
    private Symbol play,indicator;private SeekBar volume;
    private ScrollView scroll;
    private SharedPreferences prefs;
    private final ArrayList<Station> slots=new ArrayList<>();
    private final ArrayList<String> carFavorites=new ArrayList<>();
    private final Map<String,String> playlistNames=new HashMap<>();
    private static final int SPOTIFY_GREEN=0xff1ed760;
    private SpotifyMedia spotifyMedia;
    private String activePlaylist=null,spotifyMessage="";
    private boolean spotifyPending=false,spotifyObserved=false,mediaSettingsPending=false;
    private int spotifyGeneration=0;
    private Symbol carOpenPlaylist;
    private static final String CAR_PREF="car_favorites_v1";
    private boolean carConfigOpen=false;
    private int selected=-1,searchSlot=-1,searchGeneration=0,offset=0;
    private String country="DE",genre="",query="";
    private boolean searching=false,loading=false,more=false,volumeTouch=false;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newFixedThreadPool(3);
    private Future<?> request;
    private final ArrayList<Station> found=new ArrayList<>();
    private AudioManager audio;
    private Runnable debounce;
    private boolean night,settingsOpen,carMode=false,carBright=false,foreground=false;
    private static final int CAR_BG=0xff000000,CAR_TILE=0xff161616,CAR_FG=0xfff2f2f2,CAR_MUTED=0xffb7b7b7;
    private final Map<String,LinearLayout> carTiles=new LinkedHashMap<>();
    private final Map<String,TextView> carNames=new HashMap<>();
    private TextView carNow,carStatus,carBrightness;
    private Symbol carPlay;
    private String carMarked=null;
    private boolean carPlaying=false;
    private final ExecutorService logoWorker=Executors.newSingleThreadExecutor();
    private final Map<String,Bitmap> logoMemory=new HashMap<>();
    private final Set<String> logoAttempted=new HashSet<>();
    private final Map<String,List<ImageView>> logoTargets=new HashMap<>();
    private final List<Future<?>> logoJobs=new ArrayList<>();
    private int logoGeneration=0;
    private static final int VERSION_CODE=6;
    private static final String VERSION_NAME="1.4.0";
    private static final String DOWNLOAD_URL="https://github.com/lupperma-pixel/radio-plus/releases/latest/download/RadioPlus.apk";
    private static final int TRASH=-2,NO_DROP=-1;
    private int dragFrom=-1,dropTo=NO_DROP,homeScroll=0;
    private View dragSource;
    private LinearLayout footer;
    private TextView footerLabel,timerLabel;
    private Symbol footerIcon;
    private final int deleteColor=0xffc64f32;
    private int dp(float d){return Math.round(d*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);audio=(AudioManager)getSystemService(AUDIO_SERVICE);setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs=getSharedPreferences("radio_plus",MODE_PRIVATE);spotifyMedia=new SpotifyMedia(this,ui);
        loadSlots();loadCarFavorites();colors();
        if(b!=null){
            String restored=b.getString("active_playlist");
            if(playlistNames.containsKey(restored)){activePlaylist=restored;spotifyMessage="Spotify · Playlist ausgewählt";}
            if(b.getBoolean("car_mode")){
                carMode=true;carBright=b.getBoolean("car_bright");showCarMode();
            }else showHome();
        }else showHome();
        if(System.currentTimeMillis()-prefs.getLong("update_checked",0)>86400000L)checkUpdate(false);
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        out.putBoolean("car_mode",carMode);out.putBoolean("car_bright",carBright);out.putString("active_playlist",activePlaylist);
    }
    private void colors(){
        String appearance=prefs.getString("appearance","system");
        night="dark".equals(appearance)||("system".equals(appearance)&&(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        bg=night?0xff21231f:0xffefeee8;fg=night?0xffefeee8:0xff292b27;
        muted=night?0xffb3b5aa:0xff66685f;tile=night?0xff30332e:0xffe2e1da;line=night?0xff4b4d45:0xffcdcec4;
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(night?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);colors();if(carMode)showCarMode();else if(carConfigOpen)showCarConfig();else if(settingsOpen)showSettings();else if(searching)showSearch(searchSlot,false);else showHome();
    }
    private void loadSlots(){
        try{
            JSONArray json=new JSONArray(prefs.getString("slots","[]"));
            for(int i=0;i<json.length();i++){Station s=json.isNull(i)?null:Station.read(json.getJSONObject(i));slots.add(s!=null&&Station.isStream(s.url)?s:null);}
        }catch(Exception ignored){slots.clear();}
        selected=SlotActions.normalize(slots,prefs.getInt("selected",-1));
        if(selected>=slots.size()||selected<0||slots.get(selected)==null){selected=-1;for(int i=0;i<slots.size();i++)if(slots.get(i)!=null){selected=i;break;}}
    }
    private void loadCarFavorites(){
        carFavorites.clear();playlistNames.clear();
        if(!prefs.contains(CAR_PREF)){
            carFavorites.addAll(CarFavorites.initial(slots));
            if(!carFavorites.isEmpty())saveCarFavorites();
            return;
        }
        try{
            JSONArray a=new JSONArray(prefs.getString(CAR_PREF,"[]"));
            for(int i=0;i<a.length();i++){
                Object value=a.opt(i);
                if(value instanceof String){String id=(String)value;if(!SpotifyPlaylist.isKey(id))CarFavorites.add(carFavorites,id);}
                else if(value instanceof JSONObject){
                    JSONObject entry=(JSONObject)value;
                    if(!"spotify".equals(entry.optString("type")))continue;
                    String key=entry.optString("key"),name=SpotifyPlaylist.name(entry.optString("name"));
                    if(SpotifyPlaylist.isKey(key)&&!name.isEmpty()&&CarFavorites.add(carFavorites,key))playlistNames.put(key,name);
                }
            }
        }catch(JSONException ignored){}
        CarFavorites.reconcile(carFavorites,slots,playlistNames.keySet());
    }
    private void saveCarFavorites(){
        JSONArray a=new JSONArray();
        for(String id:carFavorites){
            if(playlistNames.containsKey(id)){
                JSONObject entry=new JSONObject();try{entry.put("type","spotify").put("key",id).put("name",playlistNames.get(id));a.put(entry);}catch(JSONException ignored){}
            }else if(!SpotifyPlaylist.isKey(id))a.put(id);
        }
        prefs.edit().putString(CAR_PREF,a.toString()).apply();
    }
    private void saveSlots(){
        selected=SlotActions.normalize(slots,selected);
        if(!prefs.contains(CAR_PREF)){
            carFavorites.clear();carFavorites.addAll(CarFavorites.initial(slots));
        }else{
            CarFavorites.reconcile(carFavorites,slots,playlistNames.keySet());saveCarFavorites();
        }
        JSONArray a=new JSONArray();for(Station s:slots)a.put(s==null?JSONObject.NULL:s.json());
        prefs.edit().putString("slots",a.toString()).putInt("selected",selected).apply();
    }
    private Station selectedStation(){return selected>=0&&selected<slots.size()?slots.get(selected):null;}
    private GradientDrawable shape(int color,int stroke,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
    }
    private TextView text(String s,float size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(true);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;
    }
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));}
    private void gap(LinearLayout v,int h){View a=new View(this);v.addView(a,lp(-1,h));}
    private void divider(LinearLayout v){View d=new View(this);d.setBackgroundColor(line);v.addView(d,lp(-1,1));}
    private void base(){
        root=column();root.setBackgroundColor(bg);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(a.left,a.top,a.right,a.bottom);}
            else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(root);root.requestApplyInsets();
    }
    private void showHome(){
        if(carMode)leaveCarMode();
        searching=false;settingsOpen=false;carConfigOpen=false;timerLabel=null;searchGeneration++;if(request!=null)request.cancel(true);if(debounce!=null)ui.removeCallbacks(debounce);
        base();scroll=new ScrollView(this);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));home=column();home.setPadding(dp(24),dp(17),dp(24),dp(10));scroll.addView(home,new ScrollView.LayoutParams(-1,-2));
        LinearLayout header=row();
        TextView logo=text("Radio+",36,fg,true);SpannableString span=new SpannableString("Radio+");
        span.setSpan(new android.text.style.ForegroundColorSpan(accent),5,6,0);logo.setText(span);logo.setLetterSpacing(-0.06f);
        header.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        Symbol car=symbol("car",fg,48,"Automodus starten",v->{homeScroll=scroll.getScrollY();showCarMode();});header.addView(car,lp(48,48));
        car.setOnLongClickListener(v->{homeScroll=scroll.getScrollY();showCarConfig();return true;});
        Symbol output=symbol("settings",fg,48,"Einstellungen",v->showSettings());header.addView(output,lp(48,48));home.addView(header,lp(-1,54));
        gap(home,29);
        LinearLayout info=column();info.setGravity(Gravity.CENTER);
        indicator=symbol("dot",line,16,"Wiedergabestatus",null);info.addView(indicator,lp(16,16));gap(info,6);
        stationName=text("",29,fg,true);stationName.setGravity(Gravity.CENTER);stationName.setMaxLines(2);info.addView(stationName,lp(-1,-2));
        trackName=text("",14,muted,false);trackName.setGravity(Gravity.CENTER);trackName.setMaxLines(2);info.addView(trackName,lp(-1,-2));
        deviceName=text("Smartphone",12,muted,false);deviceName.setGravity(Gravity.CENTER);gap(info,8);info.addView(deviceName,lp(-1,-2));
        status=text("",13,muted,false);status.setGravity(Gravity.CENTER);status.setMaxLines(3);info.addView(status,lp(-1,-2));home.addView(info,lp(-1,-2));gap(home,18);
        LinearLayout playRow=row();playRow.setGravity(Gravity.CENTER);
        play=symbol("play",bg,88,"Wiedergabe starten oder anhalten",v->toggle());play.setBackground(shape(fg,0,50));playRow.addView(play,lp(84,84));home.addView(playRow,lp(-1,92));
        gap(home,17);
        LinearLayout audioRow=row();Symbol vol=symbol("volume",muted,28,"Lautstärke",null);audioRow.addView(vol,lp(28,32));
        volume=new SeekBar(this);volume.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));volume.setProgressTintList(android.content.res.ColorStateList.valueOf(fg));volume.setThumbTintList(android.content.res.ColorStateList.valueOf(fg));volume.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(line));
        volume.setContentDescription("Lautstärke");volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int p,boolean user){if(user)audio.setStreamVolume(AudioManager.STREAM_MUSIC,p,0);}
            public void onStartTrackingTouch(SeekBar s){volumeTouch=true;}
            public void onStopTrackingTouch(SeekBar s){volumeTouch=false;}
        });audioRow.addView(volume,new LinearLayout.LayoutParams(0,dp(44),1));home.addView(audioRow,lp(-1,44));gap(home,13);divider(home);gap(home,17);
        for(int i=0;i<slots.size();i+=2){
            LinearLayout two=row();for(int j=i;j<Math.min(i+2,slots.size());j++){
                final int index=j;Station s=slots.get(index);boolean active=s!=null&&index==selected;
                LinearLayout button=column();button.setGravity(Gravity.CENTER_VERTICAL);button.setPadding(dp(13),dp(7),dp(13),dp(7));button.setBackground(shape(active?fg:(s==null?bg:tile),active?fg:line,3));button.setClickable(true);button.setFocusable(true);
                if(s==null){button.setGravity(Gravity.CENTER);button.addView(symbol("plus",muted,25,"",null),lp(25,25));button.setContentDescription("Freien Speicherplatz "+(index+1)+" belegen");}
                else{
                    Symbol dot=symbol("dot",active?accent:muted,9,"",null);button.addView(dot,lp(9,9));
                    TextView n=text(s.name,14,active?bg:fg,true);n.setMaxLines(2);n.setEllipsize(TextUtils.TruncateAt.END);button.addView(n,lp(-1,-2));button.setContentDescription(s.name+", Speicherplatz "+(index+1));
                    button.setOnLongClickListener(v->beginDrag(v,index));
                }
                button.setOnDragListener((v,e)->handleSlotDrag(v,e,index,active,s));
                button.setOnClickListener(v->{if(dragFrom>=0)return;if(slots.get(index)==null){homeScroll=scroll.getScrollY();showSearch(index,true);}else{selected=index;saveSlots();startRadio(slots.get(index));homeScroll=scroll.getScrollY();showHome();}});
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(66),1);if(j==i)p.rightMargin=dp(8);two.addView(button,p);
            }home.addView(two,lp(-1,66));gap(home,8);
        }
        footer=row();footer.setGravity(Gravity.CENTER);footer.setPadding(dp(12),0,dp(12),0);
        footerIcon=symbol("search",muted,20,"",null);footer.addView(footerIcon,lp(25,27));
        footerLabel=text("Sender suchen",14,muted,false);footerLabel.setPadding(dp(8),0,0,0);footer.addView(footerLabel,lp(-2,44));
        footer.setClickable(true);footer.setFocusable(true);footer.setContentDescription("Sender suchen");footer.setOnClickListener(v->{if(dragFrom<0){homeScroll=scroll.getScrollY();showSearch(freeSlot(),true);}});
        LinearLayout.LayoutParams foot=lp(-1,54);foot.setMargins(dp(24),0,dp(24),dp(12));root.addView(footer,foot);
        footer.setOnDragListener((v,e)->handleTrashDrag(e));
        root.setOnDragListener((v,e)->{
            if(!isOwnDrag(e))return false;
            if(e.getAction()==DragEvent.ACTION_DRAG_ENDED){finishDrag();return true;}
            if(e.getAction()==DragEvent.ACTION_DRAG_LOCATION){autoScroll(v,e.getY());return true;}
            return true;
        });
        if(homeScroll>0)scroll.post(()->{if(!searching&&!settingsOpen&&!carMode&&!carConfigOpen)scroll.scrollTo(0,homeScroll);});
        syncPlayer();
    }
    private int freeSlot(){for(int i=0;i<slots.size();i++)if(slots.get(i)==null)return i;return slots.size();}
    private void startRadio(Station s){
        if(activePlaylist!=null){cancelSpotifyRequest();spotifyMedia.pause();activePlaylist=null;spotifyObserved=false;spotifyMessage="";}
        Intent i=new Intent(this,RadioService.class).setAction(RadioService.PLAY).putExtra("station",s.json().toString());
        try{startForegroundService(i);}catch(Exception e){Toast.makeText(this,"Wiedergabe konnte nicht gestartet werden.",Toast.LENGTH_LONG).show();}
    }
    private void toggle(){
        Station s=selectedStation();if(s==null){showSearch(freeSlot(),true);return;}
        RadioService r=RadioService.current;
        if(r!=null&&r.wantsPlay&&s.same(r.station))r.pause();else startRadio(s);
        syncPlayer();
    }
    private void syncPlayer(){
        if(carMode){syncCar();return;}
        if(carConfigOpen)return;
        if(settingsOpen){updateTimerLabel();return;}
        if(searching||stationName==null)return;
        Station s=selectedStation();RadioService r=RadioService.current;boolean matching=r!=null&&s!=null&&s.same(r.station);
        boolean playing=matching&&r.wantsPlay;
        stationName.setText(s==null?"Sender auswählen":s.name);
        String song=matching?r.title:"";trackName.setText(song);trackName.setVisibility(song.isEmpty()?View.GONE:View.VISIBLE);
        deviceName.setText(r==null?connectedOutput():r.outputName());
        String msg=matching?(r.error.isEmpty()&&r.wantsPlay&&!r.ready?"Verbindung wird aufgebaut …":r.error):"";
        status.setText(msg);status.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);indicator.color=playing?accent:line;indicator.invalidate();
        play.kind=playing?"pause":"play";play.setContentDescription(playing?"Wiedergabe anhalten":"Wiedergabe starten");play.invalidate();
        if(!volumeTouch){volume.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));}
    }
    private final Runnable tick=new Runnable(){public void run(){syncPlayer();if(foreground)ui.postDelayed(this,carMode?1000:450);}};
    @Override protected void onResume(){
        super.onResume();foreground=true;if(carMode)applyCarWindow();
        if(mediaSettingsPending){mediaSettingsPending=false;if(carConfigOpen)showCarConfig();}
        ui.removeCallbacks(tick);ui.post(tick);
    }
    @Override protected void onPause(){
        foreground=false;ui.removeCallbacks(tick);
        if(spotifyPending){cancelSpotifyRequest();spotifyMessage="Spotify · Start nicht bestätigt";}
        if(carMode)restoreCarWindow();super.onPause();
    }
    private void applyCarWindow(){
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams a=getWindow().getAttributes();
        a.screenBrightness=carBright?WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE:0.35f;
        getWindow().setAttributes(a);
        getWindow().setStatusBarColor(CAR_BG);getWindow().setNavigationBarColor(CAR_BG);
        getWindow().getDecorView().setSystemUiVisibility(0);
    }
    private void restoreCarWindow(){
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams a=getWindow().getAttributes();a.screenBrightness=WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;getWindow().setAttributes(a);
    }
    private void leaveCarMode(){
        carMode=false;if(spotifyPending)cancelSpotifyRequest();restoreCarWindow();colors();
        carTiles.clear();carNames.clear();logoTargets.clear();logoAttempted.clear();logoMemory.clear();logoGeneration++;
        for(Future<?> job:logoJobs)job.cancel(true);logoJobs.clear();
    }
    private TextView carButton(String label,View.OnClickListener action){
        TextView t=text(label,16,CAR_FG,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(CAR_TILE,0,10));t.setOnClickListener(action);t.setFocusable(true);return t;
    }
    private void showCarMode(){
        if(!carMode)carBright=false;
        if(!carMode&&!prefs.contains(CAR_PREF)&&!carFavorites.isEmpty())saveCarFavorites();
        carMode=true;carConfigOpen=false;settingsOpen=false;searching=false;searchGeneration++;
        if(request!=null)request.cancel(true);if(debounce!=null)ui.removeCallbacks(debounce);
        carTiles.clear();carNames.clear();logoTargets.clear();carMarked=null;carPlaying=false;
        base();root.setBackgroundColor(CAR_BG);applyCarWindow();
        boolean landscape=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        int headerHeight=landscape?46:52,controlHeight=landscape?68:90,playSize=landscape?54:68,spacing=landscape?8:12;
        LinearLayout page=column();page.setPadding(dp(16),dp(landscape?6:10),dp(16),dp(landscape?6:10));root.addView(page,lp(-1,-1));
        LinearLayout head=row();
        TextView exit=carButton("‹  Beenden",v->showHome());head.addView(exit,lp(112,headerHeight));
        TextView heading=text("Radio+",24,CAR_FG,true);heading.setGravity(Gravity.CENTER);head.addView(heading,new LinearLayout.LayoutParams(0,dp(headerHeight),1));
        carBrightness=carButton(carBright?"Systemhell.":"Gedimmt",null);
        carBrightness.setContentDescription(carBright?"Display dimmen":"Systemhelligkeit verwenden");carBrightness.setOnClickListener(v->{carBright=!carBright;applyCarWindow();carBrightness.setText(carBright?"Systemhell.":"Gedimmt");carBrightness.setContentDescription(carBright?"Display dimmen":"Systemhelligkeit verwenden");});
        head.addView(carBrightness,lp(112,headerHeight));page.addView(head,lp(-1,headerHeight));gap(page,spacing);
        LinearLayout control=row();control.setPadding(dp(14),dp(7),dp(7),dp(7));control.setBackground(shape(CAR_TILE,0,12));
        LinearLayout info=column();info.setGravity(Gravity.CENTER_VERTICAL);
        carNow=text("",landscape?21:25,CAR_FG,true);carNow.setMaxLines(2);carNow.setEllipsize(TextUtils.TruncateAt.END);info.addView(carNow,lp(-1,-2));
        carStatus=text("",14,CAR_MUTED,false);carStatus.setMaxLines(2);carStatus.setEllipsize(TextUtils.TruncateAt.END);info.addView(carStatus,lp(-1,-2));
        control.addView(info,new LinearLayout.LayoutParams(0,-1,1));
        carOpenPlaylist=symbol("external",SPOTIFY_GREEN,44,"Playlist in Spotify öffnen",v->{if(activePlaylist!=null)openSpotifyLink(activePlaylist,false);});
        carOpenPlaylist.setBackground(shape(0xff202020,0,10));carOpenPlaylist.setVisibility(View.GONE);
        LinearLayout.LayoutParams openSize=lp(44,playSize);openSize.rightMargin=dp(6);control.addView(carOpenPlaylist,openSize);
        carPlay=symbol("play",CAR_FG,playSize,"Wiedergabe starten",v->carControl());carPlay.setBackground(shape(0xff333333,0,12));control.addView(carPlay,lp(playSize,playSize));
        page.addView(control,lp(-1,controlHeight));gap(page,spacing);
        LinearLayout grid=column();page.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        ArrayList<String> saved=new ArrayList<>();
        for(String id:carFavorites)if(playlistNames.containsKey(id)||CarFavorites.indexOf(slots,id)>=0)saved.add(id);
        int columns=CarFavorites.columns(saved.size(),landscape);
        if(saved.isEmpty()){
            TextView empty=text("Keine Kacheln im Automodus.\n\nWähle Radiosender oder Playlists in den Einstellungen unter Automodus konfigurieren.",19,CAR_MUTED,false);empty.setGravity(Gravity.CENTER);
            grid.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        }
        for(int i=0;i<saved.size();i+=columns){
            LinearLayout r=row();
            int rowCount=Math.min(columns,saved.size()-i);
            for(int j=0;j<rowCount;j++){
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-1,1);if(j>0)size.leftMargin=dp(10);
                final String key=saved.get(i+j);final boolean spotify=playlistNames.containsKey(key);
                final int index=CarFavorites.indexOf(slots,key);
                Station station=spotify?null:slots.get(index);
                String title=spotify?playlistNames.get(key):station.name;
                LinearLayout tileView=column();tileView.setGravity(Gravity.CENTER);tileView.setPadding(dp(8),dp(landscape?5:9),dp(8),dp(landscape?5:9));tileView.setBackground(shape(CAR_TILE,0,12));
                if(spotify){
                    Symbol music=symbol("music",SPOTIFY_GREEN,60,"",null);
                    tileView.addView(music,new LinearLayout.LayoutParams(-1,0,.50f));
                }
                ImageView icon=null;
                if(!spotify){
                    icon=new ImageView(this);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setVisibility(View.GONE);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    tileView.addView(icon,new LinearLayout.LayoutParams(-1,0,0.55f));
                }
                TextView name=text(title,22,CAR_FG,true);name.setGravity(Gravity.CENTER);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);name.setAutoSizeTextTypeUniformWithConfiguration(12,22,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                tileView.addView(name,new LinearLayout.LayoutParams(-1,0,0.45f));
                if(spotify){
                    TextView source=text("Spotify",12,SPOTIFY_GREEN,false);source.setGravity(Gravity.CENTER);source.setMaxLines(1);tileView.addView(source,lp(-1,landscape?15:19));
                }
                tileView.setContentDescription(title+(spotify?", Spotify-Playlist":""));tileView.setFocusable(true);
                if(spotify)tileView.setOnClickListener(v->selectPlaylist(key));
                else tileView.setOnClickListener(v->{selected=index;saveSlots();startRadio(station);syncCar();});
                carTiles.put(key,tileView);carNames.put(key,name);r.addView(tileView,size);if(icon!=null)loadCarLogo(station,icon);
            }
            LinearLayout.LayoutParams rowSize=new LinearLayout.LayoutParams(-1,0,1);if(i+columns<saved.size())rowSize.bottomMargin=dp(landscape?8:10);
            grid.addView(r,rowSize);
        }
        syncCar();
    }
    private void cancelSpotifyRequest(){
        spotifyGeneration++;spotifyPending=false;if(spotifyMedia!=null)spotifyMedia.cancelBrowser();
    }
    private void selectPlaylist(String key){
        if(!playlistNames.containsKey(key))return;
        cancelSpotifyRequest();
        // Keep our radio from competing for audio focus; do not touch Spotify audio itself.
        RadioService r=RadioService.current;
        if(r!=null)r.pause();
        stopService(new Intent(this,RadioService.class));
        activePlaylist=key;spotifyObserved=false;spotifyPending=true;spotifyMessage="Spotify · wird gestartet …";
        syncCar();
        final int request=spotifyGeneration;
        spotifyMedia.find(controller->{
            if(request!=spotifyGeneration||!carMode||!foreground||!key.equals(activePlaylist))return;
            PlaybackState old=SpotifyMedia.state(controller);
            String oldId=SpotifyMedia.mediaId(controller);
            if(!SpotifyMedia.request(controller,key)){openSpotifyLink(key,true);return;}
            long started=SystemClock.elapsedRealtime();
            checkSpotifyResponse(key,request,controller,old,oldId,started);
        });
    }
    private void checkSpotifyResponse(String key,int request,MediaController controller,PlaybackState old,String oldId,long started){
        ui.postDelayed(()->{
            if(request!=spotifyGeneration||!carMode||!foreground||!key.equals(activePlaylist))return;
            PlaybackState state=SpotifyMedia.state(controller);
            String id=SpotifyMedia.mediaId(controller);
            boolean changed=state!=null&&(
                !SpotifyMedia.playing(old)||(!id.isEmpty()&&!id.equals(oldId))||
                (old!=null&&old.getPosition()>3500&&state.getPosition()>=0&&state.getPosition()<1500&&state.getLastPositionUpdateTime()>old.getLastPositionUpdateTime()));
            if(SpotifyMedia.playing(state)&&changed){
                // The session reacted, but Android exposes no guaranteed Spotify playlist/index confirmation.
                spotifyPending=false;spotifyObserved=true;spotifyMessage="Spotify · Wiedergabe";syncCar();return;
            }
            if(SystemClock.elapsedRealtime()-started>=3200){openSpotifyLink(key,true);return;}
            checkSpotifyResponse(key,request,controller,old,oldId,started);
        },650);
    }
    private ActivityManager.AppTask ownAppTask(){
        try{
            ActivityManager manager=getSystemService(ActivityManager.class);
            if(manager!=null)for(ActivityManager.AppTask task:manager.getAppTasks()){
                ActivityManager.RecentTaskInfo info=task.getTaskInfo();
                if(info!=null&&(Build.VERSION.SDK_INT>=29?info.taskId:info.id)==getTaskId())return task;
            }
        }catch(Exception ignored){}
        return null;
    }
    private void openSpotifyLink(String key,boolean requestAutoplay){
        if(!playlistNames.containsKey(key)||!carMode||!foreground)return;
        cancelSpotifyRequest();activePlaylist=key;spotifyObserved=false;spotifyMessage="Spotify · ggf. dort starten";
        // An ordinary content link in the installed app. The :play form is an
        // experimental public deep-link hint, not an API or a guaranteed command.
        Intent open=new Intent(Intent.ACTION_VIEW,Uri.parse(requestAutoplay?key+":play":SpotifyPlaylist.web(key)))
            .setPackage(SpotifyPlaylist.PACKAGE).putExtra(Intent.EXTRA_REFERRER,Uri.parse("android-app://"+getPackageName()));
        // Android documents moving one's own task to the front immediately after
        // a user-initiated external launch. Only do this once, in the same foreground
        // interaction, and only for our own task. Never force a later background launch.
        ActivityManager.AppTask returnTask=requestAutoplay&&prefs.getBoolean("spotify_auto_return",true)?ownAppTask():null;
        if(returnTask!=null)open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try{
            startActivity(open);
            if(returnTask!=null){
                spotifyMessage="Spotify · Start angefragt";
                try{returnTask.moveToFront();}catch(Exception ignored){spotifyMessage="Spotify · ggf. dort starten";}
            }
        }catch(Exception first){
            // A plain link is the safe fallback if the experimental form is not handled.
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(SpotifyPlaylist.web(key))).setPackage(SpotifyPlaylist.PACKAGE));}
            catch(Exception e){spotifyMessage="Spotify · App nicht verfügbar";}
        }
        syncCar();
    }
    private void carControl(){
        if(activePlaylist!=null){
            if(spotifyPending)return;
            PlaybackState state=SpotifyMedia.state(spotifyMedia.current());
            if(spotifyObserved&&spotifyMedia.canToggle(state)&&spotifyMedia.toggle()){syncCar();return;}
            openSpotifyLink(activePlaylist,false);return;
        }
        if(selectedStation()!=null){toggle();syncCar();}
    }
    private void syncCar(){
        if(carNow==null)return;
        Station s=selectedStation();RadioService r=RadioService.current;
        boolean matching=r!=null&&s!=null&&s.same(r.station);
        if(activePlaylist!=null&&!playlistNames.containsKey(activePlaylist)){cancelSpotifyRequest();activePlaylist=null;}
        if(activePlaylist!=null&&matching&&r.wantsPlay&&!spotifyPending){
            // A radio media command from System UI can also change the audio source.
            activePlaylist=null;spotifyObserved=false;
        }
        boolean external=activePlaylist!=null,playing;
        String marked,kind,desc;
        if(external){
            PlaybackState state=SpotifyMedia.state(spotifyMedia.current());
            playing=SpotifyMedia.playing(state);
            if(!spotifyPending&&playing)spotifyObserved=true;
            setChanged(carNow,playlistNames.get(activePlaylist));
            setChanged(carStatus,spotifyPending?spotifyMessage:(playing?"Spotify · Wiedergabe aktiv":spotifyObserved&&state!=null?"Spotify · Angehalten":spotifyMessage));
            boolean controls=spotifyObserved&&spotifyMedia.canToggle(state);
            kind=controls?(playing?"pause":"play"):"external";
            desc=controls?(playing?"Spotify pausieren":"Spotify fortsetzen"):"Playlist in Spotify öffnen";
            carPlay.setEnabled(!spotifyPending);
            carOpenPlaylist.setVisibility(controls&&!spotifyPending?View.VISIBLE:View.GONE);
            marked=activePlaylist;
        }else{
            playing=matching&&r.wantsPlay;
            setChanged(carNow,s==null?"Kein Sender":s.name);
            String msg=s==null?"Kachel auswählen":matching&&!r.error.isEmpty()?r.error:playing?(r.ready?"Live":"Verbindung wird aufgebaut …"):"Angehalten";
            setChanged(carStatus,msg);
            kind=playing?"pause":"play";desc=playing?"Wiedergabe anhalten":"Wiedergabe starten";
            carPlay.setEnabled(s!=null);carOpenPlaylist.setVisibility(View.GONE);
            marked=s==null?null:s.id;
        }
        int color=external?SPOTIFY_GREEN:CAR_FG;
        if(!kind.equals(carPlay.kind)||carPlay.color!=color){carPlay.kind=kind;carPlay.color=color;carPlay.invalidate();}
        if(!desc.equals(carPlay.getContentDescription()))carPlay.setContentDescription(desc);
        if(!Objects.equals(carMarked,marked)||carPlaying!=playing){
            for(Map.Entry<String,LinearLayout> e:carTiles.entrySet()){
                boolean active=e.getKey().equals(marked),spotify=playlistNames.containsKey(e.getKey());
                int selectedColor=spotify?SPOTIFY_GREEN:accent;
                e.getValue().setBackground(shape(active?(spotify?0xff15291d:0xff292018):CAR_TILE,active?selectedColor:0,12));
                e.getValue().setSelected(active);carNames.get(e.getKey()).setTextColor(active?(spotify?SPOTIFY_GREEN:0xffffa46b):CAR_FG);
            }carMarked=marked;carPlaying=playing;
        }
    }
    private void setChanged(TextView t,String value){if(!value.contentEquals(t.getText()))t.setText(value);}
    private void loadCarLogo(Station station,ImageView target){
        String key=station.id;Bitmap existing=logoMemory.get(key);
        if(existing!=null){target.setImageBitmap(existing);target.setVisibility(View.VISIBLE);return;}
        List<ImageView> targets=logoTargets.get(key);
        if(targets==null){targets=new ArrayList<>();logoTargets.put(key,targets);}
        targets.add(target);
        if(!logoAttempted.add(key))return;
        final int generation=logoGeneration;
        logoJobs.add(logoWorker.submit(()->{
            Bitmap bitmap=StationLogo.load(getApplicationContext(),station);
            ui.post(()->{if(!carMode||isDestroyed()||generation!=logoGeneration)return;List<ImageView> views=logoTargets.remove(key);
                if(bitmap!=null){logoMemory.put(key,bitmap);if(views!=null)for(ImageView view:views){view.setImageBitmap(bitmap);view.setVisibility(View.VISIBLE);}}
            });
        }));
    }
    private String connectedOutput(){
        try{for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS))if(d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)return d.getProductName().toString();}catch(Exception ignored){}
        return "Smartphone";
    }
    private AlertDialog.Builder dialogBuilder(){return new AlertDialog.Builder(this,night?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert);}
    private void showSettings(){
        boolean fromConfig=carConfigOpen;carConfigOpen=false;
        if(!fromConfig&&!settingsOpen&&scroll!=null)homeScroll=scroll.getScrollY();
        settingsOpen=true;searching=false;searchGeneration++;if(request!=null)request.cancel(true);if(debounce!=null)ui.removeCallbacks(debounce);
        base();LinearLayout page=column();page.setPadding(dp(24),dp(17),dp(24),dp(12));root.addView(page,lp(-1,-1));
        LinearLayout head=row();head.addView(symbol("back",fg,44,"Zurück",v->showHome()),lp(44,48));head.addView(text("Einstellungen",25,fg,true),new LinearLayout.LayoutParams(0,dp(50),1));page.addView(head,lp(-1,52));
        ScrollView settingsScroll=new ScrollView(this);settingsScroll.setFillViewport(true);page.addView(settingsScroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=column();settingsScroll.addView(body,new ScrollView.LayoutParams(-1,-2));gap(body,14);
        section(body,"Automodus");
        settingLink(body,"Automodus konfigurieren",carFavorites.size()+" von "+CarFavorites.LIMIT+" Kacheln belegt",this::showCarConfig);
        gap(body,10);divider(body);gap(body,16);
        section(body,"Darstellung");
        body.addView(text("Erscheinungsbild",16,fg,true),lp(-1,34));
        LinearLayout appearance=row();
        String selectedAppearance=prefs.getString("appearance","system");
        String[] keys={"system","light","dark"},names={"System","Hell","Dunkel"};
        for(int i=0;i<keys.length;i++){
            final String key=keys[i];TextView option=option(names[i],key.equals(selectedAppearance),v->{prefs.edit().putString("appearance",key).apply();colors();showSettings();});
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);if(i<keys.length-1)p.rightMargin=dp(6);appearance.addView(option,p);
        }
        body.addView(appearance,lp(-1,42));gap(body,22);divider(body);gap(body,16);
        section(body,"Mobile Daten");
        toggleSetting(body,"Datensparende Sendersuche","Zeigt beim Suchen nur Streams mit bekannter Bitrate bis 96 kbit/s. Bereits gespeicherte Sender bleiben unverändert.","low_bitrate_search",null);
        toggleSetting(body,"Wiedergabe nur im WLAN","Unterbricht Radio, wenn die WLAN-Verbindung verloren geht. Standardmäßig aus.","wifi_only",()->{RadioService r=RadioService.current;if(r!=null)r.checkNetworkPolicy();});
        Station station=selectedStation();
        if(station!=null&&station.bitrate>0){TextView estimate=text("Aktueller Sender: ca. "+Math.round(station.bitrate*0.45)+" MB/h bei "+station.bitrate+" kbit/s (ohne Zusatzdaten)",13,muted,false);estimate.setPadding(0,dp(4),0,dp(8));body.addView(estimate,lp(-1,-2));}
        gap(body,10);divider(body);gap(body,16);section(body,"Wiedergabe");
        body.addView(text("Sleep-Timer",16,fg,true),lp(-1,32));
        timerLabel=text("",13,muted,false);timerLabel.setPadding(0,0,0,dp(6));body.addView(timerLabel,lp(-1,-2));updateTimerLabel();
        LinearLayout timers=row();int[] minutes={0,15,30,60,90};
        for(int minute:minutes){
            TextView t=option(minute==0?"Aus":minute+" min",false,v->{
                RadioService r=RadioService.current;
                if(r==null||!r.wantsPlay){if(minute>0)Toast.makeText(this,"Starte zuerst die Wiedergabe.",Toast.LENGTH_SHORT).show();return;}
                r.setSleepMinutes(minute);updateTimerLabel();
            });LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);if(minute!=90)p.rightMargin=dp(5);timers.addView(t,p);
        }
        body.addView(timers,lp(-1,42));gap(body,10);
        settingLink(body,"Bluetooth & Audiogeräte",connectedOutput(),()->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        gap(body,8);divider(body);gap(body,16);section(body,"App");
        settingLink(body,"Auf Updates prüfen","Version "+VERSION_NAME,()->checkUpdate(true));
        settingLink(body,"Radio+ teilen","Downloadlink verschicken",this::shareApp);
        settingLink(body,"Über Radio+",null,()->about());
        gap(body,15);
    }
    private void showCarConfig(){
        if(carMode)leaveCarMode();
        if(!prefs.contains(CAR_PREF))saveCarFavorites();
        carConfigOpen=true;settingsOpen=false;searching=false;timerLabel=null;
        searchGeneration++;if(request!=null)request.cancel(true);if(debounce!=null)ui.removeCallbacks(debounce);
        base();LinearLayout page=column();page.setPadding(dp(24),dp(17),dp(24),dp(12));root.addView(page,lp(-1,-1));
        LinearLayout head=row();head.addView(symbol("back",fg,44,"Zurück",v->showSettings()),lp(44,48));
        TextView heading=text("Automodus konfigurieren",23,fg,true);heading.setMaxLines(2);head.addView(heading,new LinearLayout.LayoutParams(0,dp(62),1));page.addView(head,lp(-1,62));
        TextView count=text(carFavorites.size()+" von "+CarFavorites.LIMIT+" Kacheln belegt",14,muted,false);page.addView(count,lp(-1,32));
        TextView help=text("Radiosender und Spotify-Playlists frei kombinieren. Halten und Ziehen ändert die Reihenfolge.",13,muted,false);page.addView(help,lp(-1,-2));gap(page,14);
        ScrollView list=new ScrollView(this);page.addView(list,new LinearLayout.LayoutParams(-1,0,1));LinearLayout body=column();list.addView(body,new ScrollView.LayoutParams(-1,-2));
        if(carFavorites.isEmpty()){TextView empty=text("Noch keine Kachel ausgewählt.",16,muted,false);body.addView(empty,lp(-1,64));}
        final int[] drag={-1,-1};
        for(int i=0;i<carFavorites.size();i++){
            final int index=i;final String key=carFavorites.get(i);boolean spotify=playlistNames.containsKey(key);int stationIndex=CarFavorites.indexOf(slots,key);if(!spotify&&stationIndex<0)continue;
            String name=spotify?playlistNames.get(key):slots.get(stationIndex).name;
            LinearLayout item=row();item.setPadding(dp(4),dp(4),dp(4),dp(4));item.setBackground(shape(tile,line,6));
            Symbol handle=symbol("grip",muted,34,"Kachel halten und verschieben",null);item.addView(handle,lp(36,52));
            LinearLayout copy=column();copy.setGravity(Gravity.CENTER_VERTICAL);
            TextView title=text(name,16,fg,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);copy.addView(title,lp(-1,-2));
            TextView type=text(spotify?"Spotify-Playlist":"Radiosender",12,spotify?(night?SPOTIFY_GREEN:0xff14783d):muted,false);copy.addView(type,lp(-1,-2));
            item.addView(copy,new LinearLayout.LayoutParams(0,dp(58),1));
            if(spotify){copy.setOnClickListener(v->editPlaylist(index));title.setOnClickListener(v->editPlaylist(index));}
            if(index>0)item.addView(symbol("up",muted,36,"Nach oben verschieben",v->{CarFavorites.move(carFavorites,index,index-1);saveCarFavorites();showCarConfig();}),lp(36,48));
            if(index<carFavorites.size()-1)item.addView(symbol("down",muted,36,"Nach unten verschieben",v->{CarFavorites.move(carFavorites,index,index+1);saveCarFavorites();showCarConfig();}),lp(36,48));
            item.addView(symbol("close",deleteColor,38,"Aus Automodus entfernen",v->{String removed=carFavorites.remove(index);playlistNames.remove(removed);if(removed.equals(activePlaylist)){cancelSpotifyRequest();activePlaylist=null;}saveCarFavorites();showCarConfig();}),lp(40,48));
            View.OnLongClickListener begin=v->{drag[0]=index;drag[1]=-1;boolean ok=item.startDragAndDrop(ClipData.newPlainText("Automodus",""),new View.DragShadowBuilder(item),drag,0);if(ok)item.setAlpha(.45f);else drag[0]=-1;return ok;};
            item.setOnLongClickListener(begin);handle.setOnLongClickListener(begin);title.setOnLongClickListener(begin);copy.setOnLongClickListener(begin);
            item.setOnDragListener((v,e)->{
                if(e.getLocalState()!=drag)return false;
                switch(e.getAction()){
                    case DragEvent.ACTION_DRAG_STARTED:return true;
                    case DragEvent.ACTION_DRAG_ENTERED:item.setBackground(shape(tile,accent,6));return true;
                    case DragEvent.ACTION_DRAG_EXITED:item.setBackground(shape(tile,line,6));return true;
                    case DragEvent.ACTION_DROP:drag[1]=index;return true;
                    case DragEvent.ACTION_DRAG_ENDED:item.setAlpha(1f);item.setBackground(shape(tile,line,6));if(index==drag[0]){
                        int from=drag[0],to=drag[1];drag[0]=-1;drag[1]=-1;if(e.getResult()&&CarFavorites.move(carFavorites,from,to)){saveCarFavorites();ui.post(()->{if(carConfigOpen)showCarConfig();});}
                    }return true;
                    default:return true;
                }
            });
            body.addView(item,lp(-1,66));gap(body,8);
        }
        boolean canAdd=carFavorites.size()<CarFavorites.LIMIT;
        TextView add=option(canAdd?"+  Kachel hinzufügen":"Alle 8 Kacheln belegt",false,v->{if(canAdd)chooseCarSource();});add.setEnabled(canAdd);if(!canAdd)add.setAlpha(.6f);
        page.addView(add,lp(-1,52));gap(page,8);
        if(!playlistNames.isEmpty()){
            TextView access=option(spotifyMedia.granted()?"Android-Mediensteuerung · aktiv":"Android-Mediensteuerung · optional",false,v->showMediaAccess());
            page.addView(access,lp(-1,44));gap(page,8);
            boolean autoReturn=prefs.getBoolean("spotify_auto_return",true);
            TextView returning=option("Automatische Rückkehr (Test) · "+(autoReturn?"An":"Aus"),false,v->{
                prefs.edit().putBoolean("spotify_auto_return",!autoReturn).apply();showCarConfig();
            });
            page.addView(returning,lp(-1,44));gap(page,8);
        }
        TextView preview=option("Automodus öffnen",true,v->showCarMode());page.addView(preview,lp(-1,52));
    }
    private void chooseCarSource(){
        if(carFavorites.size()>=CarFavorites.LIMIT)return;
        dialogBuilder().setTitle("Kachel hinzufügen").setItems(new String[]{"Radiosender","Spotify-Playlist"},(d,which)->{
            if(which==0)chooseCarStation();else editPlaylist(-1);
        }).setNegativeButton("Abbrechen",null).show();
    }
    private void editPlaylist(int index){
        String previous=index>=0&&index<carFavorites.size()?carFavorites.get(index):null;
        if(previous==null&&carFavorites.size()>=CarFavorites.LIMIT)return;
        LinearLayout form=column();form.setPadding(dp(20),dp(6),dp(20),dp(6));
        TextView help=text("In Spotify: Playlist → Teilen → Link kopieren. Der Link wird nur auf diesem Gerät gespeichert.",14,muted,false);form.addView(help,lp(-1,-2));gap(form,12);
        EditText name=new EditText(this);name.setSingleLine(true);name.setTextColor(fg);name.setHintTextColor(muted);name.setHint("Name der Kachel");name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        name.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if(previous!=null)name.setText(playlistNames.get(previous));form.addView(name,lp(-1,52));
        EditText link=new EditText(this);link.setSingleLine(true);link.setTextColor(fg);link.setHintTextColor(muted);link.setHint("Spotify-Playlist-Link");link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        if(previous!=null&&SpotifyPlaylist.isKey(previous))link.setText(SpotifyPlaylist.web(previous));form.addView(link,lp(-1,52));gap(form,10);
        TextView note=text("Hintergrundstart und automatische Rückkehr sind Testfunktionen. Falls nötig, die Playlist in Spotify starten und mit Zurück zum Automodus wechseln.",12,muted,false);form.addView(note,lp(-1,-2));
        ScrollView editorScroll=new ScrollView(this);editorScroll.addView(form,new ScrollView.LayoutParams(-1,-2));
        AlertDialog dialog=dialogBuilder().setTitle(previous==null?"Spotify-Playlist hinzufügen":"Playlist bearbeiten").setView(editorScroll).setPositiveButton("Speichern",null).setNegativeButton("Abbrechen",null).create();
        dialog.show();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String key=SpotifyPlaylist.parse(link.getText().toString()),label=SpotifyPlaylist.name(name.getText().toString());
            if(label.isEmpty()){name.setError("Bitte einen Namen eingeben");return;}
            if(key==null){link.setError("Vollständigen open.spotify.com/playlist/…-Link einfügen");return;}
            if(carFavorites.contains(key)&&!key.equals(previous)){link.setError("Playlist bereits belegt");return;}
            if(previous==null){if(!CarFavorites.add(carFavorites,key))return;}
            else{carFavorites.set(index,key);playlistNames.remove(previous);if(previous.equals(activePlaylist)){cancelSpotifyRequest();activePlaylist=null;}}
            playlistNames.put(key,label);saveCarFavorites();dialog.dismiss();showCarConfig();
        });
    }
    private void showMediaAccess(){
        dialogBuilder().setTitle("Android-Mediensteuerung").setMessage(
            "Optional: Für Hintergrundstart und Play/Pause kann Radio+ die reguläre Android-Mediensitzung von Spotify verwenden. Android verlangt dafür Benachrichtigungszugriff. Radio+ liest, speichert und überträgt keine Benachrichtigungen. Spotify muss die Medienbefehle selbst unterstützen. Ohne Freigabe bleiben die Playlist-Links nutzbar. Du kannst den Zugriff jederzeit in Android widerrufen.")
            .setPositiveButton("Android-Einstellungen",(d,w)->{
                try{mediaSettingsPending=true;startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
                catch(Exception e){mediaSettingsPending=false;Toast.makeText(this,"Einstellung nicht verfügbar",Toast.LENGTH_SHORT).show();}
            }).setNegativeButton("Schließen",null).show();
    }
    private void chooseCarStation(){
        if(carFavorites.size()>=CarFavorites.LIMIT)return;
        ArrayList<String> ids=new ArrayList<>();for(Station s:slots)if(s!=null&&!carFavorites.contains(s.id))ids.add(s.id);
        if(ids.isEmpty()){dialogBuilder().setTitle("Keine weiteren Favoriten").setMessage("Speichere zuerst weitere Radiosender über die normale Sendersuche.").setPositiveButton("OK",null).show();return;}
        showPicker("Radiosender auswählen",ids,id->{int i=CarFavorites.indexOf(slots,id);return i<0?"":slots.get(i).name;},"",id->{if(CarFavorites.add(carFavorites,id)){saveCarFavorites();showCarConfig();}});
    }
    private void section(LinearLayout parent,String name){
        TextView t=text(name.toUpperCase(Locale.GERMAN),11,muted,true);t.setLetterSpacing(0.055f);parent.addView(t,lp(-1,25));
    }
    private TextView option(String name,boolean active,View.OnClickListener listener){
        TextView t=text(name,13,active?bg:fg,true);t.setGravity(Gravity.CENTER);t.setBackground(shape(active?fg:tile,active?fg:line,3));t.setOnClickListener(listener);t.setFocusable(true);return t;
    }
    private void toggleSetting(LinearLayout parent,String title,String subtitle,String key,Runnable changed){
        LinearLayout r=row();r.setPadding(0,dp(9),0,dp(9));LinearLayout copy=column();
        copy.addView(text(title,15,fg,true),lp(-1,-2));TextView desc=text(subtitle,12,muted,false);desc.setPadding(0,dp(3),dp(12),0);copy.addView(desc,lp(-1,-2));r.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
        Switch sw=new Switch(this);sw.setChecked(prefs.getBoolean(key,false));sw.setContentDescription(title);sw.setThumbTintList(android.content.res.ColorStateList.valueOf(fg));
        sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{accent,line}));
        sw.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean(key,on).apply();if(changed!=null)changed.run();});r.addView(sw,lp(-2,48));
        r.setOnClickListener(v->sw.setChecked(!sw.isChecked()));parent.addView(r,lp(-1,-2));
    }
    private void settingLink(LinearLayout parent,String title,String value,Runnable click){
        LinearLayout r=row();r.setPadding(0,dp(8),0,dp(8));LinearLayout info=column();info.addView(text(title,15,fg,true),lp(-1,-2));if(value!=null)info.addView(text(value,12,muted,false),lp(-1,-2));
        r.addView(info,new LinearLayout.LayoutParams(0,-2,1));r.addView(symbol("chevron",muted,24,"",null),lp(24,30));r.setMinimumHeight(dp(52));r.setOnClickListener(v->click.run());r.setFocusable(true);parent.addView(r,lp(-1,-2));
    }
    private void updateTimerLabel(){
        if(timerLabel==null)return;
        RadioService r=RadioService.current;long left=r==null?0:r.sleepRemaining();
        String t=left>0?"Noch "+((left+59999)/60000)+" min":r!=null&&r.wantsPlay?"Aus":"Starte zuerst die Wiedergabe.";
        if(!t.contentEquals(timerLabel.getText()))timerLabel.setText(t);
    }
    private boolean beginDrag(View source,int index){
        if(dragFrom>=0||index>=slots.size()||slots.get(index)==null)return false;
        dragFrom=index;dropTo=NO_DROP;dragSource=source;
        showTrash(false);
        boolean started=source.startDragAndDrop(ClipData.newPlainText("Radio+ Speicherplatz",""),new View.DragShadowBuilder(source),Integer.valueOf(index),0);
        if(started){source.setAlpha(0.35f);return true;}
        dragFrom=-1;dragSource=null;restoreFooter();return false;
    }
    private boolean isOwnDrag(DragEvent event){
        return event.getLocalState() instanceof Integer && ((Integer)event.getLocalState())>=0 && ((Integer)event.getLocalState())<slots.size();
    }
    private void showTrash(boolean hover){
        footer.setBackground(shape(hover?deleteColor:bg,deleteColor,4));
        footerIcon.kind="trash";footerIcon.color=hover?0xffffffff:deleteColor;footerIcon.invalidate();
        footerLabel.setText("Zum Löschen hierhin ziehen");footerLabel.setTextColor(hover?0xffffffff:deleteColor);
        footer.setContentDescription("Papierkorb: Sender löschen");
    }
    private void restoreFooter(){
        footer.setBackgroundColor(Color.TRANSPARENT);footerIcon.kind="search";footerIcon.color=muted;footerIcon.invalidate();
        footerLabel.setText("Sender suchen");footerLabel.setTextColor(muted);footer.setContentDescription("Sender suchen");
    }
    private boolean handleSlotDrag(View view,DragEvent e,int index,boolean active,Station old){
        if(!isOwnDrag(e))return false;
        switch(e.getAction()){
            case DragEvent.ACTION_DRAG_STARTED:return true;
            case DragEvent.ACTION_DRAG_ENTERED:
                if(index!=dragFrom)view.setBackground(shape(active?fg:(old==null?bg:tile),accent,3));return true;
            case DragEvent.ACTION_DRAG_LOCATION:autoScroll(view,e.getY());return true;
            case DragEvent.ACTION_DRAG_EXITED:
                view.setBackground(shape(active?fg:(old==null?bg:tile),active?fg:line,3));return true;
            case DragEvent.ACTION_DROP:dropTo=index;return true;
            case DragEvent.ACTION_DRAG_ENDED:
                view.setBackground(shape(active?fg:(old==null?bg:tile),active?fg:line,3));if(index==dragFrom)finishDrag();return true;
            default:return true;
        }
    }
    private boolean handleTrashDrag(DragEvent e){
        if(!isOwnDrag(e))return false;
        switch(e.getAction()){
            case DragEvent.ACTION_DRAG_ENTERED:showTrash(true);return true;
            case DragEvent.ACTION_DRAG_EXITED:showTrash(false);return true;
            case DragEvent.ACTION_DROP:dropTo=TRASH;return true;
            default:return true;
        }
    }
    private void autoScroll(View view,float y){
        if(scroll==null||dragFrom<0)return;
        int[] a=new int[2],b=new int[2];view.getLocationOnScreen(a);scroll.getLocationOnScreen(b);
        float relative=a[1]+y-b[1];
        if(relative<dp(55))scroll.scrollBy(0,-dp(12));else if(relative>scroll.getHeight()-dp(55)&&relative<scroll.getHeight())scroll.scrollBy(0,dp(12));
    }
    private void finishDrag(){
        if(dragFrom<0)return;
        int from=dragFrom,to=dropTo;dragFrom=-1;dropTo=NO_DROP;
        if(dragSource!=null)dragSource.setAlpha(1f);dragSource=null;restoreFooter();
        if(to==NO_DROP||to==from)return;
        homeScroll=scroll.getScrollY();
        ui.post(()->{
            if(to==TRASH){
                Station removed=slots.get(from);RadioService service=RadioService.current;
                if(service!=null&&removed!=null&&removed.same(service.station))service.forgetStation();
                selected=SlotActions.delete(slots,selected,from);
                Toast.makeText(this,"Sender entfernt",Toast.LENGTH_SHORT).show();
            }else selected=SlotActions.move(slots,selected,from,to);
            saveSlots();showHome();
        });
    }
    private void saveSearchResult(Station s){
        for(int i=0;i<slots.size();i++)if(s.same(slots.get(i))&&i!=searchSlot){Toast.makeText(this,"Bereits gespeichert",Toast.LENGTH_SHORT).show();return;}
        if(searchSlot<slots.size()&&slots.get(searchSlot)!=null){Toast.makeText(this,"Speicherplatz ist belegt",Toast.LENGTH_SHORT).show();return;}
        while(slots.size()<=searchSlot)slots.add(null);
        slots.set(searchSlot,s);
        if(selected<0)selected=searchSlot;
        saveSlots();showHome();
    }
    private void showSearch(int slot,boolean reset){
        searching=true;settingsOpen=false;searchSlot=slot;searchGeneration++;if(request!=null)request.cancel(true);if(debounce!=null)ui.removeCallbacks(debounce);
        if(reset){country="DE";genre="";query="";}
        base();LinearLayout page=column();page.setPadding(dp(24),dp(17),dp(24),dp(10));root.addView(page,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout head=row();head.addView(symbol("back",fg,44,"Zurück",v->showHome()),lp(44,48));head.addView(text("Sender suchen",25,fg,true),new LinearLayout.LayoutParams(0,dp(50),1));page.addView(head,lp(-1,52));gap(page,15);
        LinearLayout inputRow=row();inputRow.setPadding(dp(12),0,dp(8),0);inputRow.setBackground(shape(tile,line,3));inputRow.addView(symbol("search",muted,22,"",null),lp(24,44));
        EditText edit=new EditText(this);edit.setSingleLine(true);edit.setTextSize(16);edit.setTextColor(fg);edit.setHintTextColor(muted);edit.setHint("Sendername");edit.setText(query);edit.setBackgroundColor(Color.TRANSPARENT);edit.setPadding(dp(12),0,0,0);
        edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);inputRow.addView(edit,new LinearLayout.LayoutParams(0,dp(48),1));
        inputRow.addView(symbol("close",muted,36,"Suche leeren",v->edit.setText("")),lp(36,44));page.addView(inputRow,lp(-1,50));gap(page,10);
        filterRow(page,"globe",countryLabel(country),()->chooseCountry());
        gap(page,7);filterRow(page,"music",genreLabel(genre),()->chooseGenre());gap(page,12);divider(page);
        searchStatus=text("",12,muted,false);page.addView(searchStatus,lp(-1,38));
        ScrollView list=new ScrollView(this);results=column();list.addView(results,new ScrollView.LayoutParams(-1,-2));page.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        edit.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){query=s.toString();scheduleSearch();}public void afterTextChanged(Editable e){}});
        edit.setOnEditorActionListener((t,id,event)->{((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(edit.getWindowToken(),0);edit.clearFocus();runSearch(false);return true;});page.setFocusableInTouchMode(true);page.requestFocus();runSearch(false);
    }
    private TextView filterRow(LinearLayout parent,String icon,String value,Runnable onClick){
        LinearLayout r=row();r.setPadding(dp(12),0,dp(10),0);r.setBackground(shape(bg,line,3));r.addView(symbol(icon,muted,21,"",null),lp(23,42));TextView label=text(value,14,fg,false);label.setPadding(dp(11),0,0,0);r.addView(label,new LinearLayout.LayoutParams(0,dp(43),1));r.addView(symbol("down",muted,20,"",null),lp(20,42));r.setOnClickListener(v->onClick.run());r.setFocusable(true);parent.addView(r,lp(-1,44));return label;
    }
    private String countryLabel(String code){return code.isEmpty()?"Weltweit":new Locale("",code).getDisplayCountry(Locale.GERMAN);}
    private void chooseCountry(){
        ArrayList<String> codes=new ArrayList<>(Arrays.asList(Locale.getISOCountries()));
        java.text.Collator collator=java.text.Collator.getInstance(Locale.GERMAN);codes.sort((a,b)->collator.compare(countryLabel(a),countryLabel(b)));codes.remove("DE");codes.add(0,"DE");codes.add(0,"");
        showPicker("Land",codes,c->countryLabel(c),country,c->{country=c;showSearch(searchSlot,false);});
    }
    private static final String[] GENRE_CODES={"","pop","rock","jazz","classical","news","talk","oldies","electronic","hip hop","country","alternative","indie","folk","ambient","religious","sports","world music","schlager"};
    private static final String[] GENRE_NAMES={"Alle Genres","Pop","Rock","Jazz","Klassik","Nachrichten","Talk","Oldies","Electronic","Hip-Hop","Country","Alternative","Indie","Folk","Ambient","Religion","Sport","Weltmusik","Schlager"};
    private String genreLabel(String g){for(int i=0;i<GENRE_CODES.length;i++)if(GENRE_CODES[i].equals(g))return GENRE_NAMES[i];return g;}
    private interface Labeler {String value(String key);}
    private interface Picker {void pick(String key);}
    private void chooseGenre(){showPicker("Musikrichtung",Arrays.asList(GENRE_CODES),this::genreLabel,genre,c->{genre=c;showSearch(searchSlot,false);});}
    private void showPicker(String title,List<String> values,Labeler label,String selectedValue,Picker onPick){
        LinearLayout content=column();content.setPadding(dp(20),dp(8),dp(20),0);
        EditText filter=new EditText(this);filter.setSingleLine(true);filter.setTextColor(fg);filter.setHintTextColor(muted);filter.setHint("Suchen");content.addView(filter,lp(-1,48));
        ListView list=new ListView(this);content.addView(list,lp(-1,330));
        ArrayList<String> filtered=new ArrayList<>(values),labels=new ArrayList<>();
        for(String v:filtered)labels.add(label.value(v)+(v.equals(selectedValue)?"  ✓":""));
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){@Override public View getView(int pos,View recycled,android.view.ViewGroup parent){TextView v=(TextView)super.getView(pos,recycled,parent);v.setTextColor(fg);return v;}};list.setAdapter(adapter);
        AlertDialog dialog=dialogBuilder().setTitle(title).setView(content).setNegativeButton("Abbrechen",null).create();
        filter.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){filtered.clear();labels.clear();for(String v:values)if(label.value(v).toLowerCase(Locale.GERMAN).contains(s.toString().toLowerCase(Locale.GERMAN))){filtered.add(v);labels.add(label.value(v)+(v.equals(selectedValue)?"  ✓":""));}adapter.notifyDataSetChanged();}public void afterTextChanged(Editable e){}});
        list.setOnItemClickListener((p,v,pos,id)->{String x=filtered.get(pos);dialog.dismiss();onPick.pick(x);});dialog.show();dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
    private void scheduleSearch(){
        if(debounce!=null)ui.removeCallbacks(debounce);searchGeneration++;if(request!=null)request.cancel(true);
        results.removeAllViews();searchStatus.setText("Suche …");debounce=()->runSearch(false);ui.postDelayed(debounce,400);
    }
    private void runSearch(boolean append){
        if(!searching)return;
        if(debounce!=null)ui.removeCallbacks(debounce);if(request!=null)request.cancel(true);
        final int token=++searchGeneration;if(!append){offset=0;found.clear();results.removeAllViews();}
        loading=true;searchStatus.setText("Sender werden geladen …");
        final String q=query.trim(),c=country,g=genre;final int at=offset;
        request=worker.submit(()->{
            try{List<Station> list=RadioDirectory.search(q,c,g,at,prefs.getBoolean("low_bitrate_search",false));ui.post(()->{if(!searching||token!=searchGeneration)return;loading=false;for(Station s:list){boolean exists=false;for(Station x:found)if(s.same(x)){exists=true;break;}if(!exists)found.add(s);}offset=at+80;more=list.size()>=70;renderResults();});}
            catch(Exception e){ui.post(()->{if(!searching||token!=searchGeneration)return;loading=false;searchStatus.setText("Senderdatenbank nicht erreichbar");if(!append)results.removeAllViews();else if(results.getChildCount()>0)results.removeViewAt(results.getChildCount()-1);resultButton("Erneut versuchen",()->runSearch(append));});}
        });
    }
    private void resultButton(String value,Runnable cb){
        TextView t=text(value,14,accent,true);t.setGravity(Gravity.CENTER);t.setOnClickListener(v->cb.run());results.addView(t,lp(-1,48));
    }
    private void renderResults(){
        results.removeAllViews();searchStatus.setText((prefs.getBoolean("low_bitrate_search",false)?"Bis 96 kbit/s · ":"")+(found.isEmpty()?"Keine passenden Sender":found.size()+" Sender"));
        for(Station s:found){
            boolean saved=false;for(Station x:slots)if(s.same(x)){saved=true;break;}
            LinearLayout item=row();item.setPadding(0,dp(8),0,dp(8));LinearLayout info=column();
            TextView n=text(s.name,16,fg,true);n.setMaxLines(2);n.setEllipsize(TextUtils.TruncateAt.END);info.addView(n,lp(-1,-2));
            String subtitle=s.country; if(s.bitrate>0)subtitle+=(subtitle.isEmpty()?"":" · ")+s.bitrate+" kbit/s"; if(!s.tags.isEmpty()){String[] tags=s.tags.split(",");String first=tags[0].trim();if(!first.isEmpty())subtitle+=(subtitle.isEmpty()?"":" · ")+first;}if(!subtitle.isEmpty()){TextView sub=text(subtitle,12,muted,false);sub.setMaxLines(1);sub.setEllipsize(TextUtils.TruncateAt.END);info.addView(sub,lp(-1,-2));}
            item.addView(info,new LinearLayout.LayoutParams(0,-2,1));final boolean isSaved=saved;
            item.addView(symbol(saved?"check":"plus",saved?accent:muted,44,isSaved?"Bereits gespeichert":"Sender speichern",null),lp(44,48));
            item.setOnClickListener(v->saveSearchResult(s));item.setFocusable(true);results.addView(item,lp(-1,-2));divider(results);
        }
        if(more)resultButton("Weitere Sender laden",()->{if(!loading)runSearch(true);});
    }
    @Override public void onBackPressed(){if(carConfigOpen)showSettings();else if(carMode||searching||settingsOpen)showHome();else super.onBackPressed();}
    private void shareApp(){
        String message="Radio+ – kostenloses Internetradio für Android ohne App-Werbung: "+DOWNLOAD_URL;
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT,"Radio+ für Android").putExtra(Intent.EXTRA_TEXT,message);
        try{startActivity(Intent.createChooser(send,"Radio+ teilen"));}
        catch(ActivityNotFoundException e){
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null){clipboard.setPrimaryClip(ClipData.newPlainText("Radio+ Download",DOWNLOAD_URL));Toast.makeText(this,"Downloadlink kopiert",Toast.LENGTH_SHORT).show();}
        }
    }
    private void about(){dialogBuilder().setTitle("Radio+ "+VERSION_NAME).setMessage("Internetradio · Radio Browser\n\nKeine Registrierung, keine App-Werbung. Sender können eigene Werbung ausstrahlen.\n\nSender halten ihre Streams selbst bereit. Die IP-Adresse wird an die Senderdatenbank und die ausgewählten Streamanbieter übermittelt.").setPositiveButton("Updates prüfen",(d,w)->checkUpdate(true)).setNegativeButton("Schließen",null).show();}
    private void checkUpdate(boolean manual){
        worker.submit(()->{
            HttpURLConnection c=null;
            try{
                c=(HttpURLConnection)new URL("https://raw.githubusercontent.com/lupperma-pixel/radio-plus/main/downloads/version.json").openConnection();c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setUseCaches(false);
                JSONObject o=new JSONObject(RadioDirectory.read(c.getInputStream(),10000));int version=o.getInt("versionCode");String name=o.optString("versionName");
                ui.post(()->{prefs.edit().putLong("update_checked",System.currentTimeMillis()).apply();if(isFinishing()||isDestroyed())return;if(carMode||carConfigOpen)return;if(version>VERSION_CODE)dialogBuilder().setTitle("Radio+ "+name+" verfügbar").setMessage("Eine neue Version kann über GitHub installiert werden.").setPositiveButton("Herunterladen",(d,w)->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/lupperma-pixel/radio-plus/raw/refs/heads/main/downloads/RadioPlus.apk")))).setNegativeButton("Später",null).show();else if(manual)Toast.makeText(this,"Radio+ ist aktuell.",Toast.LENGTH_SHORT).show();});
            }catch(Exception e){if(manual)ui.post(()->Toast.makeText(this,"Updateprüfung momentan nicht möglich.",Toast.LENGTH_SHORT).show());}finally{if(c!=null)c.disconnect();}
        });
    }
    private Symbol symbol(String type,int color,int size,String name,View.OnClickListener cb){
        Symbol s=new Symbol(type,color);s.setContentDescription(name);if(cb!=null){s.setOnClickListener(cb);s.setFocusable(true);}else if(name.isEmpty())s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return s;
    }
    private final class Symbol extends View{
        String kind;int color;final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Symbol(String k,int c){super(MainActivity.this);kind=k;color=c;}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);float viewSize=Math.min(getWidth(),getHeight());float scale=(kind.equals("play")||kind.equals("pause"))?viewSize/49f:viewSize/39f;
            canvas.save();canvas.translate(getWidth()/2f,getHeight()/2f);canvas.scale(scale,scale);p.setColor(color);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
            Path x=new Path();
            switch(kind){
                case "dot":p.setStyle(Paint.Style.FILL);canvas.drawCircle(0,0,8,p);break;
                case "play":p.setStyle(Paint.Style.FILL);x.moveTo(-5,-9);x.lineTo(9,0);x.lineTo(-5,9);x.close();canvas.drawPath(x,p);break;
                case "pause":p.setStyle(Paint.Style.FILL);canvas.drawRoundRect(-7,-9,-2,9,0.8f,0.8f,p);canvas.drawRoundRect(2,-9,7,9,0.8f,0.8f,p);break;
                case "car":
                    canvas.drawRoundRect(-11,-3,11,7,3,3,p);x.moveTo(-8,-3);x.lineTo(-5,-9);x.lineTo(5,-9);x.lineTo(8,-3);canvas.drawPath(x,p);canvas.drawLine(-8,7,-8,10,p);canvas.drawLine(8,7,8,10,p);canvas.drawCircle(-6,2,1,p);canvas.drawCircle(6,2,1,p);break;
                case "settings":
                    canvas.drawCircle(0,0,3.8f,p);
                    for(int i=0;i<8;i++){double a=i*Math.PI/4;float r=9.6f;canvas.drawLine((float)(6.4*Math.cos(a)),(float)(6.4*Math.sin(a)),(float)(r*Math.cos(a)),(float)(r*Math.sin(a)),p);}
                    canvas.drawCircle(0,0,7,p);break;
                case "trash":
                    canvas.drawLine(-10,-7,10,-7,p);canvas.drawRoundRect(-7,-12,7,-7,2,2,p);canvas.drawRoundRect(-7,-7,7,10,1.5f,1.5f,p);canvas.drawLine(-2,-3,-2,6,p);canvas.drawLine(2,-3,2,6,p);break;
                case "speaker":canvas.drawRoundRect(-8,-11,8,11,2,2,p);canvas.drawCircle(0,-5,1.9f,p);canvas.drawCircle(0,4,4,p);break;
                case "volume":x.moveTo(-10,-4);x.lineTo(-6,-4);x.lineTo(0,-9);x.lineTo(0,9);x.lineTo(-6,4);x.lineTo(-10,4);x.close();canvas.drawPath(x,p);canvas.drawArc(-7,-7,7,7,-54,108,false,p);canvas.drawArc(-12,-12,12,12,-50,100,false,p);break;
                case "plus":canvas.drawLine(-8,0,8,0,p);canvas.drawLine(0,-8,0,8,p);break;
                case "search":canvas.drawCircle(-2,-2,7,p);canvas.drawLine(3,3,10,10,p);break;
                case "back":canvas.drawLine(-9,0,9,0,p);canvas.drawLine(-9,0,-2,-7,p);canvas.drawLine(-9,0,-2,7,p);break;
                case "close":canvas.drawLine(-7,-7,7,7,p);canvas.drawLine(-7,7,7,-7,p);break;
                case "chevron":canvas.drawLine(-3,-6,3,0,p);canvas.drawLine(3,0,-3,6,p);break;
                case "external":
                    canvas.drawRoundRect(-10,-5,5,10,2,2,p);canvas.drawLine(-1,1,10,-10,p);canvas.drawLine(1,-10,10,-10,p);canvas.drawLine(10,-10,10,-1,p);break;
                case "grip":p.setStyle(Paint.Style.FILL);for(int k=-1;k<=1;k++){canvas.drawCircle(-3,k*6,1.4f,p);canvas.drawCircle(3,k*6,1.4f,p);}break;
                case "up":canvas.drawLine(-6,3,0,-3,p);canvas.drawLine(0,-3,6,3,p);break;
                case "down":canvas.drawLine(-6,-3,0,3,p);canvas.drawLine(0,3,6,-3,p);break;
                case "check":canvas.drawLine(-8,0,-2,6,p);canvas.drawLine(-2,6,9,-7,p);break;
                case "globe":canvas.drawCircle(0,0,10,p);canvas.drawOval(-4,-10,4,10,p);canvas.drawLine(-10,0,10,0,p);break;
                case "music":canvas.drawOval(-9,4,-2,10,p);canvas.drawOval(3,1,10,7,p);canvas.drawLine(-2,7,-2,-9,p);canvas.drawLine(10,4,10,-12,p);canvas.drawLine(-2,-9,10,-12,p);break;
            }canvas.restore();
        }
    }
    @Override protected void onDestroy(){ui.removeCallbacksAndMessages(null);worker.shutdownNow();logoWorker.shutdownNow();if(spotifyMedia!=null)spotifyMedia.close();restoreCarWindow();super.onDestroy();}
}
