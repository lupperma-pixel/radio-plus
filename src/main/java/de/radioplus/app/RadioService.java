package de.radioplus.app;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.net.*;
import android.os.*;
import java.util.concurrent.*;
import org.json.JSONObject;

public class RadioService extends Service {
    static final String PLAY="de.radioplus.app.PLAY", TOGGLE="de.radioplus.app.TOGGLE", STOP="de.radioplus.app.STOP";
    static RadioService current;
    Station station;
    String title="", error="";
    boolean wantsPlay=false, ready=false;
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ExecutorService metadataWorker=Executors.newSingleThreadExecutor();
    private Future<?> metadataJob;
    private long generation=0;
    private int errors=0;
    private ConnectivityManager connectivity;
    private long sleepDeadline=0;
    private final Runnable sleepEnd=()->{sleepDeadline=0;pause();};
    private final ConnectivityManager.NetworkCallback networkCallback=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){handler.post(()->checkNetworkPolicy());}
        @Override public void onLost(Network n){handler.post(()->checkNetworkPolicy());}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities caps){handler.post(()->checkNetworkPolicy());}
    };
    private static final String CHANNEL="radio_playback";
    private final BroadcastReceiver noisy=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){pause();}};
    @Override public void onCreate(){
        super.onCreate();current=this;
        connectivity=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        try{connectivity.registerDefaultNetworkCallback(networkCallback);}catch(Exception ignored){}
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)pause();},handler).build();
        session=new MediaSession(this,"RadioPlus");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){if(station!=null)begin(station);}
            @Override public void onPause(){pause();}
            @Override public void onStop(){stopAll();}
        },handler);
        session.setSessionActivity(openApp());session.setActive(true);
        NotificationManager nm=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Radiowiedergabe",NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null,null);nm.createNotificationChannel(channel);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisy,new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }
    private PendingIntent openApp(){
        return PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private PendingIntent action(String s,int req) {
        return PendingIntent.getService(this,req,new Intent(this,RadioService.class).setAction(s),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopAll();return START_NOT_STICKY;}
        String a=intent.getAction();
        if(PLAY.equals(a)){
            try{
                Station next=Station.read(new JSONObject(intent.getStringExtra("station")));
                if(!Station.isStream(next.url))throw new IllegalArgumentException();
                begin(next);
            }catch(Exception e){stopAll();}
        }else if(TOGGLE.equals(a)){
            if(wantsPlay)pause();else if(station!=null)begin(station);else stopAll();
        }else if(STOP.equals(a))stopAll();
        return START_NOT_STICKY;
    }
    void begin(Station s){
        releasePlayer();station=s;title="";error="";wantsPlay=true;ready=false;errors=0;
        // Start the foreground service immediately, before asynchronous buffering.
        updateSession();startForeground(12,notification());
        if(!networkAllowed()){fail("Wiedergabe nur im WLAN. Ändere die Einstellung oder verbinde dich mit WLAN.");return;}
        if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){fail("Audioausgabe momentan nicht verfügbar.");return;}
        connect();
    }
    private void connect(){
        if(!networkAllowed()){fail("WLAN nicht verfügbar. Wiedergabe angehalten.");return;}
        final long token=++generation;
        try{
            player=new MediaPlayer();MediaPlayer p=player;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            p.setOnPreparedListener(mp->{
                if(token!=generation||!wantsPlay)return;
                try{mp.start();ready=true;error="";publish();scheduleMetadata(token,0);}catch(Exception e){connectionError(token);}
            });
            p.setOnErrorListener((mp,what,extra)->{connectionError(token);return true;});
            p.setOnCompletionListener(mp->connectionError(token));
            p.setDataSource(station.url);p.prepareAsync();
            handler.postDelayed(()->{if(token==generation&&wantsPlay&&!ready)connectionError(token);},18000);
        }catch(Exception e){connectionError(token);}
    }
    private void connectionError(long token){
        if(token!=generation||!wantsPlay)return;
        releasePlayer();ready=false;
        if(++errors<=2){
            error="Verbindung wird wiederhergestellt …";publish();long g=generation;
            handler.postDelayed(()->{if(wantsPlay&&g==generation)connect();},1800L*errors);
        }else fail("Sender nicht erreichbar. Erneut versuchen oder anderen Sender wählen.");
    }
    private void fail(String msg){clearSleep();error=msg;releasePlayer();wantsPlay=false;ready=false;title="";audio.abandonAudioFocusRequest(focus);publish();stopForeground(STOP_FOREGROUND_DETACH);}
    void pause(){
        if(!wantsPlay)return;
        clearSleep();releasePlayer();wantsPlay=false;ready=false;title="";error="";audio.abandonAudioFocusRequest(focus);publish();stopForeground(STOP_FOREGROUND_DETACH);
    }
    private boolean networkAllowed(){
        if(!getSharedPreferences("radio_plus",MODE_PRIVATE).getBoolean("wifi_only",false))return true;
        try{
            Network n=connectivity.getActiveNetwork();NetworkCapabilities cap=n==null?null:connectivity.getNetworkCapabilities(n);
            return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        }catch(Exception e){return false;}
    }
    void checkNetworkPolicy(){if(wantsPlay&&!networkAllowed())fail("WLAN nicht verfügbar. Wiedergabe angehalten.");}
    void setSleepMinutes(int minutes){
        clearSleep();if(minutes<=0||!wantsPlay)return;
        long duration=minutes*60_000L;sleepDeadline=SystemClock.elapsedRealtime()+duration;handler.postDelayed(sleepEnd,duration);
    }
    long sleepRemaining(){return sleepDeadline==0?0:Math.max(0,sleepDeadline-SystemClock.elapsedRealtime());}
    private void clearSleep(){sleepDeadline=0;handler.removeCallbacks(sleepEnd);}
    void forgetStation(){stopAll();}
    private void releasePlayer(){
        generation++;
        if(metadataJob!=null){metadataJob.cancel(true);metadataJob=null;}
        if(player!=null){try{player.release();}catch(Exception ignored){}player=null;}
    }
    private void scheduleMetadata(long token,long delay){
        handler.postDelayed(()->{
            if(token!=generation||!wantsPlay||!ready||station==null)return;
            if(!networkAllowed()){checkNetworkPolicy();return;}
            String url=station.url;
            metadataJob=metadataWorker.submit(()->{
                String found="";
                try{found=RadioDirectory.currentTitle(url);}catch(Exception ignored){}
                final String delivered=found;
                handler.post(()->{if(token!=generation||!wantsPlay)return;if(!delivered.equals(title)){title=delivered;publish();}scheduleMetadata(token,25000);});
            });
        },delay);
    }
    String outputName(){
        if(player!=null&&Build.VERSION.SDK_INT>=28){
            try{
                AudioDeviceInfo d=player.getRoutedDevice();
                if(d!=null&&d.getType()!=AudioDeviceInfo.TYPE_BUILTIN_SPEAKER&&d.getType()!=AudioDeviceInfo.TYPE_BUILTIN_EARPIECE){
                    String name=d.getProductName().toString();return name.isEmpty()?"Externes Audiogerät":name;
                }
            }catch(Exception ignored){}
        }
        try {
            for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
                if(d.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)return d.getProductName().toString();
            }
        }catch(Exception ignored){}
        return "Smartphone";
    }
    private void updateSession(){
        if(station==null)return;
        MediaMetadata.Builder md=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,station.name);
        if(!title.isEmpty())md.putString(MediaMetadata.METADATA_KEY_ARTIST,title);
        session.setMetadata(md.build());
        int state=wantsPlay?(ready?PlaybackState.STATE_PLAYING:PlaybackState.STATE_BUFFERING):PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP).setState(state,PlaybackState.PLAYBACK_POSITION_UNKNOWN,wantsPlay?1f:0f).build());
    }
    private Notification notification(){
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_note)
            .setContentTitle(station==null?"Radio+":station.name)
            .setContentText(!title.isEmpty()?title:(!error.isEmpty()?error:wantsPlay?(ready?"":"Verbindung wird aufgebaut …"):"Angehalten"))
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setOngoing(wantsPlay)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1))
            .addAction(new Notification.Action.Builder(wantsPlay?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,wantsPlay?"Pause":"Wiedergabe",action(TOGGLE,1)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Beenden",action(STOP,2)).build());
        return b.build();
    }
    private void publish(){updateSession();getSystemService(NotificationManager.class).notify(12,notification());}
    private void stopAll(){clearSleep();releasePlayer();wantsPlay=false;ready=false;title="";audio.abandonAudioFocusRequest(focus);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){
        releasePlayer();audio.abandonAudioFocusRequest(focus);
        handler.removeCallbacksAndMessages(null);metadataWorker.shutdownNow();
        try{connectivity.unregisterNetworkCallback(networkCallback);}catch(Exception ignored){}
        unregisterReceiver(noisy);session.setActive(false);session.release();if(current==this)current=null;
        getSystemService(NotificationManager.class).cancel(12);super.onDestroy();
    }
}
