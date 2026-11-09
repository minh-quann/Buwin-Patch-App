/*
 * Copyright 2026 Buwin contributors
 * https://github.com/minh-quann/buwin-tiktok-patches
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.extension.tiktok.feedfilter;

import com.ss.android.ugc.aweme.feed.model.Aweme;

public interface IFilter {
    boolean getEnabled();
    boolean getFiltered(Aweme item);
}

