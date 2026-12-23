package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

/**
 * Shared UI helpers for Localhost-ADB ({@code 127.0.0.1:5555}) assistants.
 */
final class LocalAdbUi {

    private LocalAdbUi() {}

    static boolean isPackageEnabled(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
        int setting = pm.getApplicationEnabledSetting(pkg);
        return setting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (setting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && ai.enabled);
    }

    static String formatError(Context context, LocalAdbClient.Result res) {
        switch (res.errorType) {
            case CONNECTION_REFUSED:
                return context.getString(R.string.stock_launcher_err_refused);
            case AUTH_TIMEOUT:
                return context.getString(R.string.stock_launcher_err_auth_timeout);
            case PROTOCOL_ERROR:
                return context.getString(R.string.stock_launcher_err_protocol, res.errorDetail);
            case IO_ERROR:
            default:
                return context.getString(R.string.stock_launcher_err_io, res.errorDetail);
        }
    }

    static String safeMessage(Exception e) {
        String msg = e.getMessage();
        return (msg == null || msg.isEmpty()) ? e.getClass().getSimpleName() : msg;
    }
}
