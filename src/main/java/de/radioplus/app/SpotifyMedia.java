package de.radioplus.app;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.service.media.MediaBrowserService;

/** Ordinary OS media controls only. Never accesses Spotify's internal APIs or audio. */
final class SpotifyMedia {
    private final Context context;
    private final Handler ui;
    private MediaBrowser browser;
    private MediaController controller;
    private boolean fromBrowser=false;
    private Runnable browserTimeout;
    interface Result{void ready(MediaController c);}
    SpotifyMedia(Context context,Handler ui){this.context=context;this.ui=ui;}
    boolean granted(){
        try{
            if(Build.VERSION.SDK_INT>=27){
                NotificationManager nm=context.getSystemService(NotificationManager.class);
                return nm!=null&&nm.isNotificationListenerAccessGranted(new ComponentName(context,MediaAccessService.class));
            }
            String enabled=android.provider.Settings.Secure.getString(context.getContentResolver(),"enabled_notification_listeners");
            if(enabled!=null)for(String part:enabled.split(":"))if(new ComponentName(context,MediaAccessService.class).equals(ComponentName.unflattenFromString(part)))return true;
        }catch(Exception ignored){}
        return false;
    }
    MediaController current(){
        // Check specifically for Spotify, never read other apps' media or notifications.
        if(granted())try{
            MediaSessionManager m=context.getSystemService(MediaSessionManager.class);
            if(m!=null)for(MediaController c:m.getActiveSessions(new ComponentName(context,MediaAccessService.class))){
                if(SpotifyPlaylist.PACKAGE.equals(c.getPackageName())){controller=c;fromBrowser=false;return c;}
            }
        }catch(Exception ignored){}
        // A notification-access token is discarded if access is revoked or the
        // session disappears. A token obtained through a public browser stays usable
        // only as long as that session remains alive.
        if(fromBrowser&&controller!=null&&state(controller)!=null)return controller;
        controller=null;fromBrowser=false;return null;
    }
    static PlaybackState state(MediaController c){
        if(c==null)return null;try{return c.getPlaybackState();}catch(Exception e){return null;}
    }
    static boolean supports(PlaybackState s,long actions){
        return s!=null&&(s.getActions()&actions)!=0;
    }
    static boolean playing(PlaybackState s){
        return s!=null&&(s.getState()==PlaybackState.STATE_PLAYING||s.getState()==PlaybackState.STATE_BUFFERING||s.getState()==PlaybackState.STATE_CONNECTING);
    }
    static String mediaId(MediaController c){
        if(c==null)return "";try{
            MediaMetadata md=c.getMetadata();
            if(md==null)return "";
            String id=md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
            // Metadata only as transient evidence of a playback change, never logged or saved.
            if(id==null||id.isEmpty())id=md.getString(MediaMetadata.METADATA_KEY_TITLE);
            return id==null?"":id;
        }catch(Exception e){return "";}
    }
    static boolean canRequest(PlaybackState s){
        return supports(s,PlaybackState.ACTION_PLAY_FROM_URI|PlaybackState.ACTION_PLAY_FROM_MEDIA_ID);
    }
    static boolean request(MediaController c,String key){
        if(c==null||!SpotifyPlaylist.isKey(key))return false;
        PlaybackState s=state(c);
        try{
            if(supports(s,PlaybackState.ACTION_PLAY_FROM_URI)){c.getTransportControls().playFromUri(Uri.parse(key),null);return true;}
            // Spotify's public URI is an app-specific playlist identifier. The player
            // may decline this standard Android request; no special commands are used.
            if(supports(s,PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)){c.getTransportControls().playFromMediaId(key,null);return true;}
        }catch(Exception ignored){}
        return false;
    }
    boolean pause(){
        MediaController c=current();PlaybackState s=state(c);
        if(!playing(s))return false;
        try{
            if(supports(s,PlaybackState.ACTION_PAUSE)){c.getTransportControls().pause();return true;}
            if(supports(s,PlaybackState.ACTION_PLAY_PAUSE)){c.dispatchMediaButtonEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_MEDIA_PAUSE));c.dispatchMediaButtonEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_MEDIA_PAUSE));return true;}
        }catch(Exception ignored){}
        return false;
    }
    boolean toggle(){
        MediaController c=current();PlaybackState s=state(c);
        if(c==null||s==null)return false;
        if(playing(s))return pause();
        try{
            if(supports(s,PlaybackState.ACTION_PLAY)){c.getTransportControls().play();return true;}
            if(supports(s,PlaybackState.ACTION_PLAY_PAUSE)){c.dispatchMediaButtonEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_MEDIA_PLAY));c.dispatchMediaButtonEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_MEDIA_PLAY));return true;}
        }catch(Exception ignored){}
        return false;
    }
    boolean canToggle(PlaybackState s){
        return supports(s,PlaybackState.ACTION_PLAY_PAUSE|(playing(s)?PlaybackState.ACTION_PAUSE:PlaybackState.ACTION_PLAY));
    }
    /** Discover a publicly exported Android MediaBrowser service if the media app
     * offers one. Respect permissions and onConnectionFailed; do not retry restricted services. */
    void find(Result result){
        cancelBrowser();
        MediaController c=current();
        if(c!=null){result.ready(c);return;}
        ComponentName service=null;
        try{
            Intent i=new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(SpotifyPlaylist.PACKAGE);
            for(ResolveInfo info:context.getPackageManager().queryIntentServices(i,0)){
                ServiceInfo s=info.serviceInfo;
                if(s!=null&&SpotifyPlaylist.PACKAGE.equals(s.packageName)&&s.exported&&s.enabled&&
                   (s.permission==null||context.checkSelfPermission(s.permission)==PackageManager.PERMISSION_GRANTED)){
                    service=new ComponentName(s.packageName,s.name);break;
                }
            }
        }catch(Exception ignored){}
        if(service==null){result.ready(null);return;}
        final MediaBrowser[] attempt={null};
        final boolean[] done={false};
        MediaBrowser.ConnectionCallback callback=new MediaBrowser.ConnectionCallback(){
            private void deliver(MediaController value){
                if(done[0]||browser!=attempt[0])return;done[0]=true;
                if(browserTimeout!=null){ui.removeCallbacks(browserTimeout);browserTimeout=null;}
                // Do not keep another app's service alive after the request.
                if(value!=null){controller=value;fromBrowser=true;}
                try{result.ready(value);}finally{if(browser==attempt[0])cancelBrowser();}
            }
            @Override public void onConnected(){
                try{
                    MediaController c=new MediaController(context,attempt[0].getSessionToken());
                    deliver(SpotifyPlaylist.PACKAGE.equals(c.getPackageName())?c:null);
                }catch(Exception e){deliver(null);}
            }
            @Override public void onConnectionFailed(){deliver(null);}
            @Override public void onConnectionSuspended(){deliver(null);}
        };
        try{
            attempt[0]=new MediaBrowser(context,service,callback,null);browser=attempt[0];
            browserTimeout=()->{if(browser==attempt[0]&&!done[0]){done[0]=true;cancelBrowser();result.ready(null);}};
            ui.postDelayed(browserTimeout,1600);browser.connect();
        }catch(Exception e){cancelBrowser();result.ready(null);}
    }
    void cancelBrowser(){
        if(browserTimeout!=null){ui.removeCallbacks(browserTimeout);browserTimeout=null;}
        MediaBrowser old=browser;browser=null;if(old!=null)try{old.disconnect();}catch(Exception ignored){}
    }
    void close(){cancelBrowser();controller=null;fromBrowser=false;}
}
