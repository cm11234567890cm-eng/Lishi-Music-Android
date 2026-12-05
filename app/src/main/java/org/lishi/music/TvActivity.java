package org.lishi.music;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** First TV preview: native D-pad controls and regional discovery. */
public final class TvActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout rows;
    private TextView status;
    private MediaController player;
    private ListenableFuture<MediaController> future;
    private int generation;
    private boolean en;
    private String tr(String zh,String english){return en?english:zh;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Button button(String label,Runnable r){
        Button b=new Button(this); b.setText(label); b.setAllCaps(false);
        b.setTextSize(20); b.setMinHeight(dp(64)); b.setFocusable(true);
        b.setOnClickListener(v->r.run()); return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        en=getSharedPreferences("global_music_settings",MODE_PRIVATE).getBoolean("english",!java.util.Locale.getDefault().getLanguage().equals("zh"));
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(32),dp(24),dp(32),dp(24));
        TextView title=new TextView(this);title.setText(tr("全球音乐 · 电视预览","Global Music · TV preview"));title.setTextSize(32);root.addView(title);
        LinearLayout controls=new LinearLayout(this);
        controls.addView(button(tr("热门音乐","Trending"),this::trending));
        controls.addView(button(tr("南非榜单","South Africa"),()->chart("za")));
        controls.addView(button(tr("中国榜单","China"),()->chart("cn")));
        controls.addView(button(tr("美国榜单","USA"),()->chart("us")));
        root.addView(controls);
        LinearLayout playback=new LinearLayout(this);
        playback.addView(button(tr("播放 / 暂停","Play / pause"),()->{if(player!=null){if(player.isPlaying())player.pause();else player.play();}}));
        playback.addView(button(tr("上一首","Previous"),()->{if(player!=null)player.seekToPreviousMediaItem();}));
        playback.addView(button(tr("下一首","Next"),()->{if(player!=null)player.seekToNextMediaItem();}));
        playback.addView(button(tr("语言","Language"),()->{getSharedPreferences("global_music_settings",MODE_PRIVATE).edit().putBoolean("english",!en).apply();recreate();}));
        root.addView(playback);
        status=new TextView(this);status.setTextSize(18);root.addView(status);
        ScrollView scroll=new ScrollView(this);rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);scroll.addView(rows);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);controls.getChildAt(0).requestFocus();
        future=new MediaController.Builder(this,new SessionToken(this,new android.content.ComponentName(this,PlaybackService.class))).buildAsync();
        future.addListener(()->{try{if(!isDestroyed())player=future.get();}catch(Exception ignored){}},this::runOnUiThread);
        trending();
    }
    private void trending(){
        int token=++generation;rows.removeAllViews();status.setText(tr("加载公开热门音乐…","Loading public trending tracks…"));
        worker.execute(()->{try{List<Track> tracks=Catalog.trending();runOnUiThread(()->{if(isDestroyed()||token!=generation)return;status.setText("Audius · "+tracks.size());
            for(int i=0;i<tracks.size();i++){final int index=i;Track t=tracks.get(i);rows.addView(button(t.title+" · "+t.creator,()->play(tracks,index)));}
        });}catch(Exception ex){failed(token);}});
    }
    private void play(List<Track> tracks,int index){
        if(player==null){status.setText(tr("播放器尚未就绪","Player not ready"));return;}
        ArrayList<MediaItem> list=new ArrayList<>();
        for(Track t:tracks)list.add(new MediaItem.Builder().setUri(t.audio).setMediaMetadata(new MediaMetadata.Builder().setTitle(t.title).setArtist(t.creator).build()).build());
        player.setMediaItems(list,index,0);player.prepare();player.play();
        status.setText(tr("请求播放：","Playing request: ")+tracks.get(index).title);
    }
    private void chart(String code){
        int token=++generation;rows.removeAllViews();status.setText(tr("加载地区榜单…","Loading regional chart…"));
        worker.execute(()->{try{org.json.JSONObject feed=Catalog.countryChart(code);org.json.JSONArray songs=feed.getJSONArray("results");
            runOnUiThread(()->{if(isDestroyed()||token!=generation)return;status.setText("Apple Music · "+songs.length()+"/100 · "+tr("官方链接，非内置播放","Official links, not in-app playback"));
                for(int i=0;i<songs.length();i++){org.json.JSONObject item=songs.optJSONObject(i);if(item==null)continue;String url=item.optString("url");rows.addView(button((i+1)+". "+item.optString("name")+" · "+item.optString("artistName"),()->open(url)));}
            });
        }catch(Exception ex){failed(token);}});
    }
    private void open(String url){if(!ExternalLinks.allowed(url)){status.setText(tr("链接不在允许的站点列表中","Link host is not allowed"));return;}try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception ex){status.setText(tr("此电视没有兼容的外部播放器","No compatible external player on this TV"));}}
    private void failed(int token){runOnUiThread(()->{if(!isDestroyed()&&token==generation)status.setText(tr("加载失败，请重试","Loading failed; try again"));});}
    @Override protected void onDestroy(){generation++;worker.shutdownNow();if(future!=null)MediaController.releaseFuture(future);super.onDestroy();}
}
