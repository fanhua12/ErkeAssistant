package com.erke.assistant.util;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 后台执行 + 主线程回调，避免在每个界面里重复写线程切换。 */
public final class Async {

    public interface Callback<T> {
        void onResult(T value, Exception error);
    }

    private static final ExecutorService POOL = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Async() {
    }

    public static <T> void call(Callable<T> task, Callback<T> callback) {
        POOL.execute(() -> {
            T value = null;
            Exception error = null;
            try {
                value = task.call();
            } catch (Exception e) {
                error = e;
            }
            final T v = value;
            final Exception err = error;
            MAIN.post(() -> callback.onResult(v, err));
        });
    }
}
