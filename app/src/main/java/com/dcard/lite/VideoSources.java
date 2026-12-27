package com.dcard.lite;

import java.net.URI;
import java.util.*;
import org.json.*;

/** Extract only playable HTTPS media, never posters, web embeds or API endpoints. */
final class VideoSources {
    static final class Source {
        final String url, mime;
        Source(String url,String mime) { this.url=url; this.mime=mime; }
    }
    private final LinkedHashMap<String,Source> sources = new LinkedHashMap<>();
    List<Source> list() { return new ArrayList<>(sources.values()); }
    void add(JSONObject obj,boolean metadata) { walk(obj,"",metadata,0); }

    private void walk(Object value,String hint,boolean metadata,int depth) {
        if (value==null || depth>5 || sources.size()>=12) return;
        if (value instanceof JSONArray a) {
            for (int i=0;i<Math.min(24,a.length());i++) walk(a.opt(i),hint,metadata,depth+1);
        } else if (value instanceof JSONObject o) {
            String type=o.optString("mimeType",o.optString("type","")).toLowerCase(Locale.ROOT);
            if (type.contains("mpegurl") || type.equals("hls")) hint="hls";
            if (type.contains("dash")) hint="dash";
            if (type.equals("video/mp4") || type.equals("video/webm")) hint="file";
            for (Iterator<String> it=o.keys();it.hasNext();) {
                String key=it.next();
                String k=key.toLowerCase(Locale.ROOT).replace("_","").replace("-","");
                if (k.contains("thumb") || k.contains("poster") || k.contains("preview") || k.contains("image")) continue;
                String kind=hint;
                if (k.contains("hls") || k.contains("m3u8")) kind="hls";
                else if (k.contains("dash") || k.contains("mpd")) kind="dash";
                else if (k.contains("mp4") || k.equals("downloadurl")) kind="file";
                else if (!k.matches("url|src|uri|normalizedurl|playbackurl|videourl|streamurl|playback|video|source[s]?|file[s]?|stream[s]?|variant[s]?|manifest[s]?|data|media|formats|[0-9]+p?|original|high|low|medium|default|auto")) continue;
                walk(o.opt(key),kind,metadata,depth+1);
            }
        } else if (value instanceof String url) {
            if (url.startsWith("//")) url="https:"+url;
            try {
                URI u=URI.create(url);
                if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost()==null || u.getUserInfo()!=null) return;
                String path=u.getPath().toLowerCase(Locale.ROOT);
                if (path.matches(".*[.](jpg|png|gif|webp|jpeg|avif|html?)$") ||
                        path.matches("/v1/videos/[a-z0-9_-]+/?")) return;
                String mime=null;
                if (path.endsWith(".m3u8")) mime="application/x-mpegURL";
                else if (path.endsWith(".mpd")) mime="application/dash+xml";
                else if (!path.matches(".*[.](mp4|webm|mov|m4v|mkv)$")) {
                    if (hint.equals("hls")) mime="application/x-mpegURL";
                    else if (hint.equals("dash")) mime="application/dash+xml";
                    else if (!metadata && !hint.equals("file")) return;
                }
                sources.putIfAbsent(url,new Source(url,mime));
            } catch (IllegalArgumentException ignored) {}
        }
    }
}
