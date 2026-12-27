package com.dcard.lite;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import java.util.*;
import java.util.concurrent.Executor;

@androidx.media3.common.util.UnstableApi
final class VideoViewer extends MediaDialog {
    interface Resolver { List<VideoSources.Source> resolve(RequestScope scope) throws Exception; }
    private final PlayerView surface;
    private final ExoPlayer player;
    private final Resolver resolver;
    private final Executor executor;
    private final TextView retry;
    private final ProgressBar spinner;
    private RequestScope scope;
    private int position;
    private List<VideoSources.Source> items=Collections.emptyList();
    private boolean released, paused;
    private boolean resume=true;
    Runnable rendered;

    VideoViewer(Activity a,Executor executor,Resolver resolver) {
        super(a);
        this.executor=executor;
        this.resolver=resolver;
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
                .setUserAgent(Session.UA).setConnectTimeoutMs(10000).setReadTimeoutMs(15000)
                .setDefaultRequestProperties(Collections.singletonMap("Referer", Session.BASE));
        player=new ExoPlayer.Builder(a)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(a,http)))
                .build();
        player.setAudioAttributes(AudioAttributes.DEFAULT,true);
        player.setHandleAudioBecomingNoisy(true);
        surface=new PlayerView(a);
        surface.setControllerShowTimeoutMs(3000);
        surface.setPlayer(player);
        root.addView(surface,new FrameLayout.LayoutParams(-1,-1));
        spinner=new ProgressBar(a);
        root.addView(spinner,new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.CENTER));
        retry=button("视频加载失败 · 重试",false);
        retry.setOnClickListener(v -> resolve());
        root.addView(retry,new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        placeClose();
        player.addListener(new Player.Listener() {
            @Override public void onIsPlayingChanged(boolean active) { surface.setKeepScreenOn(active); }
            @Override public void onRenderedFirstFrame() { if (rendered!=null) rendered.run(); }
            @Override public void onPlaybackStateChanged(int state) {
                if (released) return;
                if (state==Player.STATE_READY || state==Player.STATE_ENDED) spinner.setVisibility(View.GONE);
                if (state==Player.STATE_BUFFERING) spinner.setVisibility(View.VISIBLE);
            }
            @Override public void onPlayerError(PlaybackException e) {
                if (released) return;
                int next=position+1;
                if (next<items.size()) root.post(() -> { if (!released && position+1==next) play(next); });
                else fail("视频暂时无法播放 · 重试");
            }
        });
    }

    @Override protected void onStart() { super.onStart(); resolve(); }
    private void fail(String message) {
        spinner.setVisibility(View.GONE);
        retry.setText(message);
        retry.setVisibility(View.VISIBLE);
        surface.hideController();
    }
    private void resolve() {
        if (released) return;
        if (scope!=null) scope.cancel();
        RequestScope attempt=scope=new RequestScope();
        retry.setVisibility(View.GONE);
        spinner.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            try {
                List<VideoSources.Source> results=resolver.resolve(attempt);
                host.runOnUiThread(() -> {
                    if (released || scope!=attempt) return;
                    items=results;
                    if (items.isEmpty()) fail("未找到可播放的视频 · 重试");
                    else play(0);
                });
            } catch (Exception error) {
                host.runOnUiThread(() -> {
                    if (!released && scope==attempt) fail("获取视频失败 · 重试");
                });
            }
        });
    }
    private void play(int index) {
        position=index;
        VideoSources.Source source=items.get(index);
        MediaItem.Builder item=new MediaItem.Builder().setUri(source.url);
        if (source.mime!=null) item.setMimeType(source.mime);
        player.setMediaItem(item.build());
        player.prepare();
        if (!paused) player.play();
    }
    void pauseForBackground() {
        if (released || paused) return;
        resume=player.getPlayWhenReady() || items.isEmpty();
        paused=true;
        player.pause();
    }
    void foreground() {
        if (paused && !released && resume) player.play();
        paused=false;
    }
    @Override protected void onStop() {
        if (!released) {
            released=true;
            if (scope!=null) scope.cancel();
            surface.setPlayer(null);
            player.release();
        }
        super.onStop();
    }
}
