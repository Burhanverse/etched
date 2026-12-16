// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only

package org.mozilla.geckoview;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.core.view.WindowInsetsCompat;

/**
 * Package-scoped bridge extending {@link GeckoView} inside :engine-gecko so Etched can forward
 * effective CSS safe-area insets and IME window insets explicitly without reflection.
 *
 * <p>GeckoView's internal {@code Display.onGlobalLayout()} reads raw root window insets rather than
 * Compose/view margins, which causes double-insetting in safe-area mode and zero env() insets when
 * layout triggers before compositor attach. Forwarding explicitly through this bridge keeps env()
 * exact in both safe-area and edge-to-edge modes, and prevents browser-owned IME (Omnibox/Find)
 * from resizing the webpage.
 */
public abstract class GeckoSafeAreaBridge extends GeckoView {
    protected GeckoSafeAreaBridge(@NonNull Context context) {
        super(context);
    }

    /** Forwards effective CSS safe-area insets (px) to the active GeckoDisplay, if attached. */
    protected final void dispatchSafeAreaInsets(int top, int right, int bottom, int left) {
        GeckoSession session = getSession();
        GeckoDisplay display = session != null ? session.getDisplay() : null;
        if (display != null) {
            display.safeAreaInsetsChanged(top, right, bottom, left);
        }
    }

    /** Forwards effective root WindowInsetsCompat (for IME sizing) to the active GeckoDisplay. */
    protected final void dispatchGeckoWindowInsets(@NonNull WindowInsetsCompat insets) {
        GeckoSession session = getSession();
        GeckoDisplay display = session != null ? session.getDisplay() : null;
        if (display != null) {
            display.windowInsetsChanged(insets);
        }
    }
}
