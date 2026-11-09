/*
 * Copyright 2026 Buwin contributors
 * https://github.com/minh-quann/buwin-tiktok-patches
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feedfilter;

import app.morphe.extension.tiktok.settings.Settings;
import com.ss.android.ugc.aweme.feed.model.Aweme;

import java.util.List;

public class ImageVideoFilter implements IFilter {
    @Override
    public boolean getEnabled() {
        return Settings.HIDE_IMAGE.get();
    }

    @Override
    public boolean getFiltered(Aweme item) {
        return isPhotoPost(item);
    }

    public static boolean isPhotoPost(Aweme item) {
        // TikTok 43.6.2: Aweme no longer exposes isImage()/isPhotoMode().
        List imageInfos = item.getImageInfos();
        boolean isImage = imageInfos != null && !imageInfos.isEmpty();
        boolean isPhotoMode =
            item.getPhotoModeImageInfo() != null || item.getPhotoModeTextInfo() != null;
        return isImage || isPhotoMode;
    }
}

