package com.winlator.core;

import android.app.Activity;

import androidx.activity.ComponentActivity;

import com.modloader.xtools.ui.SuitePreloader;

public class PreloaderDialog {
    private final Activity activity;
    private SuitePreloader preloader;

    public PreloaderDialog(Activity activity) {
        this.activity = activity;
    }

    public synchronized void show(int textResId) {
        if (isShowing()) return;
        if (preloader == null && activity instanceof ComponentActivity) {
            preloader = new SuitePreloader((ComponentActivity)activity);
        }
        if (preloader != null) preloader.show(activity.getString(textResId));
    }

    public void showOnUiThread(final int textResId) {
        activity.runOnUiThread(() -> show(textResId));
    }

    public synchronized void close() {
        if (preloader != null) preloader.close();
    }

    public void closeOnUiThread() {
        activity.runOnUiThread(this::close);
    }

    public boolean isShowing() {
        return preloader != null && preloader.isShowing();
    }
}