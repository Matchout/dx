package com.dcard.lite;

import android.content.*;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.util.function.LongConsumer;

final class Gallery {
    static String write(ContentResolver resolver, InputStream source, String mime,
                        String name, LongConsumer progress) throws IOException {
        boolean video = mime.startsWith("video/");
        String folder = (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + "/DcardLite";
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, folder);
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
        if (uri == null) throw new IOException("无法创建媒体文件");
        boolean complete = false;
        try {
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) throw new IOException("无法写入");
                long total = 0;
                byte[] buffer = new byte[65536];
                for (int n; (n = source.read(buffer)) != -1;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    out.write(buffer, 0, n);
                    total += n;
                    progress.accept(total);
                }
                if (total == 0) throw new IOException("空文件");
            }
            cv.clear();
            cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(uri, cv, null, null) != 1) throw new IOException("保存失败");
            complete = true;
            return "已保存到 " + folder;
        } finally {
            if (!complete) resolver.delete(uri, null, null);
        }
    }
}
