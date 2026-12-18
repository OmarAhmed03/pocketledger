package com.pocketledger;

import androidx.activity.result.ActivityResultRegistry;
import androidx.activity.result.ActivityResultRegistryOwner;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.core.app.ActivityOptionsCompat;

/**
 * No-op {@link ActivityResultRegistryOwner} for screenshot tests. Screens with
 * voice/receipt buttons call rememberLauncherForActivityResult, which needs an
 * owner; on a device MainActivity provides it, but Paparazzi has no Activity.
 * Written in Java so it compiles whether the AndroidX interface is declared in
 * Java or Kotlin.
 */
public final class FakeResultRegistryOwner implements ActivityResultRegistryOwner {
    private final ActivityResultRegistry registry = new ActivityResultRegistry() {
        @Override
        public <I, O> void onLaunch(
                int requestCode,
                ActivityResultContract<I, O> contract,
                I input,
                ActivityOptionsCompat options) {
            // Nothing is ever launched while rendering a screenshot.
        }
    };

    @Override
    public ActivityResultRegistry getActivityResultRegistry() {
        return registry;
    }
}
