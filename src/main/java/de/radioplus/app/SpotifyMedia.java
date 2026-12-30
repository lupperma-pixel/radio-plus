package de.radioplus.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.service.media.MediaBrowserService;
import java.util.List;

/** A single user-initiated Android media request. No privileged session access,
 * Spotify SDK, app impersonation, guessed internal IDs or background app starts. */
final class SpotifyMedia {
    interface Result { void finished(String message); }
    private final Context context;
    private final Handler handler;
    private MediaBrowser browser;
    private Runnable timeout;
    private int generation;

    SpotifyMedia(Context context, Handler handler) {
        this.context=context;
        this.handler=handler;
    }

    void cancel() {
        generation++;
        if(timeout!=null){handler.removeCallbacks(timeout);timeout=null;}
        MediaBrowser old=browser;browser=null;
        if(old!=null)try{old.disconnect();}catch(RuntimeException ignored){}
    }

    void play(String key, Result result) {
        cancel();
        if(!SpotifyPlaylist.isKey(key)){result.finished("Ungültige Playlist");return;}
        final int request=generation;
        try {
            PackageManager pm=context.getPackageManager();
            List<ResolveInfo> services=pm.queryIntentServices(
                new Intent(MediaBrowserService.SERVICE_INTERFACE).setPackage(SpotifyPlaylist.PACKAGE),0);
            ServiceInfo service=null;
            for(ResolveInfo info:services){
                ServiceInfo s=info.serviceInfo;
                if(s!=null&&SpotifyPlaylist.PACKAGE.equals(s.packageName)&&s.exported&&s.enabled
                    &&(s.permission==null||pm.checkPermission(s.permission,context.getPackageName())==PackageManager.PERMISSION_GRANTED)){
                    service=s;break;
                }
            }
            if(service==null){finish(request,result,"Kein Medienzugriff · Spotify öffnen");return;}
            browser=new MediaBrowser(context,new ComponentName(service.packageName,service.name),
                new MediaBrowser.ConnectionCallback(){
                    @Override public void onConnected(){
                        if(request!=generation||browser==null)return;
                        try{
                            MediaController controller=new MediaController(context,browser.getSessionToken());
                            if(!SpotifyPlaylist.PACKAGE.equals(controller.getPackageName())){
                                finish(request,result,"Kein Medienzugriff · Spotify öffnen");return;
                            }
                            PlaybackState state=controller.getPlaybackState();
                            long actions=state==null?0:state.getActions();
                            if((actions&PlaybackState.ACTION_PLAY_FROM_URI)!=0){
                                controller.getTransportControls().playFromUri(Uri.parse(key),null);
                                finish(request,result,"Spotify · Start angefragt");return;
                            }
                            if((actions&PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)!=0){
                                // Only play a media ID if Spotify itself resolves the exact stored
                                // playlist as a playable item. Never guess internal ID formats.
                                browser.getItem(key,new MediaBrowser.ItemCallback(){
                                    @Override public void onItemLoaded(MediaBrowser.MediaItem item){
                                        if(request!=generation)return;
                                        try{
                                            if(item!=null&&item.isPlayable()&&key.equals(item.getMediaId())){
                                                controller.getTransportControls().playFromMediaId(item.getMediaId(),null);
                                                finish(request,result,"Spotify · Start angefragt");
                                            }else finish(request,result,"Playlist nicht verfügbar · Spotify öffnen");
                                        }catch(RuntimeException e){finish(request,result,"Start nicht möglich · Spotify öffnen");}
                                    }
                                    @Override public void onError(String id){
                                        finish(request,result,"Playlist nicht verfügbar · Spotify öffnen");
                                    }
                                });
                            }else finish(request,result,"Kein Playlist-Start · Spotify öffnen");
                        }catch(RuntimeException e){finish(request,result,"Kein Medienzugriff · Spotify öffnen");}
                    }
                    @Override public void onConnectionFailed(){finish(request,result,"Medienzugriff abgelehnt · Spotify öffnen");}
                    @Override public void onConnectionSuspended(){finish(request,result,"Medienverbindung getrennt · Spotify öffnen");}
                },null);
            // Bound the connection lifetime. This is a failure timeout only,
            // never a trigger for a media command or a foreground change.
            timeout=()->finish(request,result,"Keine Spotify-Antwort · Spotify öffnen");
            handler.postDelayed(timeout,6500);
            browser.connect();
        }catch(RuntimeException e){finish(request,result,"Kein Medienzugriff · Spotify öffnen");}
    }

    private void finish(int request, Result result, String message){
        if(request!=generation)return;
        cancel();
        result.finished(message);
    }
}
