package com.github.yingsuopro.service;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;

import com.github.yingsuopro.BuildConfig;
import com.github.yingsuopro.utils.GoUtils;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

import androidx.preference.PreferenceManager;
import rikka.shizuku.Shizuku;

public final class MockLocationAccess implements ServiceConnection {
    public static final String SETTING = "setting_shizuku";
    private static final String SESSION_FILE = "mock_location_session";
    private static final String PREVIOUS = "previous_mock_app";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static MockLocationAccess session;

    private final Context app;
    private final SharedPreferences state;
    private final Shizuku.UserServiceArgs args;
    private IMockLocation service;
    private Runnable onReady;
    private boolean busy;

    private MockLocationAccess(Context context) {
        app = context.getApplicationContext();
        state = app.getSharedPreferences(SESSION_FILE, Context.MODE_PRIVATE);
        args = new Shizuku.UserServiceArgs(new ComponentName(app, MockLocationUserService.class))
                .processNameSuffix("mock_location").daemon(false).version(BuildConfig.VERSION_CODE);
    }

    public static boolean enabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(SETTING, false);
    }

    public static boolean authorized() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void start(Activity activity, BooleanSupplier startSimulation) {
        if (session != null && session.busy) {
            GoUtils.DisplayToast(activity, "正在切换模拟位置权限，请稍候");
            return;
        }
        if (GoUtils.isAllowMockLocation(activity)) {
            startSimulation.getAsBoolean();
            return;
        }
        boolean auto = enabled(activity);
        boolean ready = auto && authorized();
        if (!ready || ServiceGo.isRunning()) {
            if (auto && !ready) {
                GoUtils.DisplayToast(activity, "Shizuku 未启动或未授权，可手动选择影梭");
            }
            GoUtils.showEnableMockLocationDialog(activity);
            return;
        }
        MockLocationAccess access = new MockLocationAccess(activity);
        access.connect(() -> access.acquire(activity, startSimulation));
    }

    private void connect(Runnable ready) {
        session = this;
        busy = true;
        onReady = ready;
        MAIN.postDelayed(timeout, 12000);
        try {
            Shizuku.bindUserService(args, this);
        } catch (RuntimeException e) {
            unavailable();
        }
    }

    private final Runnable timeout = () -> {
        if (session == this && onReady != null) unavailable();
    };

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        if (session != this || onReady == null) return;
        MAIN.removeCallbacks(timeout);
        service = IMockLocation.Stub.asInterface(binder);
        Runnable ready = onReady;
        onReady = null;
        ready.run();
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        if (session == this) unavailable();
    }

    private void unavailable() {
        GoUtils.DisplayToast(app, "Shizuku 连接失败，请在开发者选项中检查模拟位置应用");
        close();
    }

    private void close() {
        session = null;
        onReady = null;
        MAIN.removeCallbacks(timeout);
        try {
            Shizuku.unbindUserService(args, this, true);
        } catch (RuntimeException ignored) {
            // Shizuku 已断开时，保留恢复记录供下次启动使用。
        }
    }

    private void acquire(Activity activity, BooleanSupplier startSimulation) {
        WORKER.execute(() -> {
            boolean granted = false;
            try {
                String previous = service.selectedApp();
                if (app.getPackageName().equals(previous)) {
                    granted = true;
                } else if (previous != null) {
                    // 先持久化再修改系统选择，进程被终止后仍能恢复。
                    granted = state.edit().putString(PREVIOUS, previous).commit() && service.enable(previous);
                }
            } catch (RemoteException | RuntimeException ignored) {
                // 统一回到主线程处理手动设置和回滚。
            }
            boolean success = granted && GoUtils.isAllowMockLocation(app);
            MAIN.post(() -> {
                if (session != this) return;
                busy = false;
                if (!activity.isFinishing() && !activity.isDestroyed() && activity.hasWindowFocus()) {
                    if (success && enabled(app)) {
                        if (startSimulation.getAsBoolean()) return;
                    } else if (!success) {
                        GoUtils.DisplayToast(app, "自动选择失败，请检查 Shizuku 和系统调试权限");
                        GoUtils.showEnableMockLocationDialog(activity);
                    }
                }
                release(app);
            });
        });
    }

    // 正常停止和异常退出后的补偿使用同一条恢复路径。
    public static void release(Context context) {
        if (ServiceGo.isRunning() || (session != null && session.busy)) return;
        if (!context.getSharedPreferences(SESSION_FILE, Context.MODE_PRIVATE).contains(PREVIOUS)) {
            if (session != null) session.close();
            return;
        }
        MockLocationAccess access = session != null ? session : new MockLocationAccess(context);
        if (access.service != null && access.service.asBinder().isBinderAlive()) {
            access.restore();
        } else if (authorized()) {
            access.connect(access::restore);
        } else {
            GoUtils.DisplayToast(access.app, "尚未恢复模拟位置应用，请启动并授权 Shizuku 或手动检查");
        }
    }

    private void restore() {
        busy = true;
        WORKER.execute(() -> {
            boolean restored = false;
            try {
                restored = service.restore(state.getString(PREVIOUS, null));
                if (restored) state.edit().remove(PREVIOUS).commit();
            } catch (RemoteException | RuntimeException ignored) {
                // 恢复失败时保留记录。
            }
            boolean success = restored;
            MAIN.post(() -> {
                if (session != this) return;
                if (!success) GoUtils.DisplayToast(app, "恢复失败，请手动检查模拟位置应用");
                close();
            });
        });
    }
}
