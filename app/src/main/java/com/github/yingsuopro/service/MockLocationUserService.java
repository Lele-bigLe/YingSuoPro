package com.github.yingsuopro.service;

import android.os.Binder;

import androidx.annotation.Keep;

import com.github.yingsuopro.BuildConfig;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// 仅在 Shizuku 的独立进程中执行，接口只管理当前用户的模拟位置选择。
@Keep
public final class MockLocationUserService extends IMockLocation.Stub {
    private static final String SELF = BuildConfig.APPLICATION_ID;
    private static final String OP = "MOCK_LOCATION";
    private String user;
    private String saved;

    private static String appOps(String... args) throws IOException {
        String[] cmd = new String[args.length + 2];
        cmd[0] = "/system/bin/cmd";
        cmd[1] = "appops";
        System.arraycopy(args, 0, cmd, 2, args.length);
        Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            if (!process.waitFor(4, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IOException("appops failed");
            }
            StringBuilder result = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                result.append(line).append('\n');
            }
            return result.toString().trim();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } finally {
            process.destroy();
        }
    }

    private static boolean validPackage(String name) {
        return name != null && name.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)*");
    }

    private Set<String> selections() throws IOException {
        // Android 每个用户占用 100000 个 UID；销毁回调来自 Shizuku，须沿用首次调用的用户。
        if (user == null) user = Integer.toString(Binder.getCallingUid() / 100000);
        Set<String> apps = new LinkedHashSet<>();
        String result = appOps("query-op", "--user", user, OP, "allow");
        if (result.isEmpty() || result.equals("No operations.")) return apps;
        for (String pkg : result.split("\n")) {
            if (!validPackage(pkg)) throw new IOException("Unexpected appops result");
            // 部分系统的 query-op 会混入其他用户的记录。
            String mode = appOps("get", "--user", user, pkg, OP);
            if (mode.startsWith(OP + ": allow") || mode.contains("\n" + OP + ": allow")) {
                apps.add(pkg);
            } else if (!mode.startsWith("No operations.") && !mode.contains(OP + ": ")) {
                throw new IOException("Unexpected mock location mode");
            }
        }
        return apps;
    }

    private void set(String pkg, String mode) throws IOException {
        if (!validPackage(pkg) || !appOps("set", "--user", user, pkg, OP, mode).isEmpty()) {
            throw new IOException("Cannot change mock location");
        }
    }

    @Override
    public synchronized String selectedApp() {
        try {
            Set<String> apps = selections();
            if (apps.size() > 1) return null;
            return apps.isEmpty() ? "" : apps.iterator().next();
        } catch (IOException e) {
            return null;
        }
    }

    @Override
    public synchronized boolean enable(String previous) {
        if (previous == null || !previous.equals(selectedApp())) return false;
        if (SELF.equals(previous)) return true;
        saved = previous;
        try {
            set(SELF, "allow");
            if (!previous.isEmpty()) set(previous, "deny");
            if (SELF.equals(selectedApp())) return true;
        } catch (IOException ignored) {
            // 部分完成也要撤回。
        }
        restore(previous);
        return false;
    }

    @Override
    public synchronized boolean restore(String previous) {
        if (previous == null || SELF.equals(previous)) return false;
        try {
            Set<String> apps = selections();
            if (apps.contains(SELF)) {
                // 即使旧应用已卸载，也要撤回本次授予影梭的权限。
                boolean restorePrevious = apps.size() == 1 && !previous.isEmpty();
                try {
                    if (restorePrevious) set(previous, "allow");
                } finally {
                    set(SELF, "deny");
                }
                Set<String> after = selections();
                if (after.contains(SELF) || (restorePrevious && !after.contains(previous))) return false;
            }
            saved = null;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public synchronized void destroy() {
        if (saved != null) restore(saved);
        System.exit(0);
    }
}
