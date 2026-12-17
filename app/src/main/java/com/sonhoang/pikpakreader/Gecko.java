package com.sonhoang.pikpakreader;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.util.List;

/** One GeckoRuntime for the whole app, plus the extensions: our helper and uBlock Origin. */
public final class Gecko {

    private Gecko() { }

    public static final String HELPER_ID = "ppreader@sonhoang";
    public static final String UBO_ID = "uBlock0@raymondhill.net";
    public static final String UBO_XPI = "https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi";

    /** Receives page events from the helper extension (on the UI thread). */
    public interface Listener {
        void onHelperMessage(JSONObject msg);
        /** uBlock Origin (or another extension) asked to show its pop-up; host it in this session. */
        GeckoResult<GeckoSession> onExtensionPopup(WebExtension ext);
    }

    private static GeckoRuntime runtime;
    private static volatile Listener listener;
    private static boolean helperReady, uboChecked;
    /** Activity shown when an install prompt comes in (null = install silently, used for uBlock). */
    private static volatile Activity promptHost;

    /** AdGuard DNS (default servers: blocks ads and trackers), DNS-over-HTTPS. */
    static final String ADGUARD_DOH = "https://dns.adguard-dns.com/dns-query";

    /**
     * TRR "first": names go to AdGuard, and only when AdGuard cannot be reached does Firefox fall back to the
     * phone's DNS (a blocked name answered by AdGuard is not retried elsewhere).
     */
    private static int dnsMode(Context c) {
        return Prefs.adguardDns(c) ? GeckoRuntimeSettings.TRR_MODE_FIRST : GeckoRuntimeSettings.TRR_MODE_OFF;
    }

    /** Apply the AdGuard DNS switch to a running browser at once. */
    public static synchronized void applyDns(Context c) {
        if (runtime == null) return;
        runtime.getSettings().setTrustedRecursiveResolverUri(ADGUARD_DOH);
        runtime.getSettings().setTrustedRecursiveResolverMode(dnsMode(c));
    }

    public static synchronized GeckoRuntime runtime(Context c) {
        if (runtime == null) {
            GeckoRuntimeSettings s = new GeckoRuntimeSettings.Builder()
                    .consoleOutput(false)
                    .aboutConfigEnabled(false)
                    .trustedRecursiveResolverUri(ADGUARD_DOH)
                    .trustedRecursiveResolverMode(dnsMode(c))
                    .build();
            runtime = GeckoRuntime.create(c.getApplicationContext(), s);
            runtime.getWebExtensionController().setPromptDelegate(new InstallPrompt());
        }
        return runtime;
    }

    public static void setListener(Listener l) { listener = l; }

    public static void setPromptHost(Activity a) { promptHost = a; }

    /** Load our helper extension and make sure uBlock Origin is installed (first run: from AMO). */
    public static void setup(Context ctx) {
        GeckoRuntime rt = runtime(ctx);
        WebExtensionController wc = rt.getWebExtensionController();
        if (!helperReady) {
            helperReady = true;
            wc.ensureBuiltIn("resource://android/assets/ppreader/", HELPER_ID).accept(
                    ext -> { if (ext != null) ext.setMessageDelegate(HELPER, "browser"); },
                    e -> helperReady = false);
        }
        if (!uboChecked) {
            uboChecked = true;
            wc.list().accept(list -> {
                WebExtension ubo = find(list, UBO_ID);
                if (ubo != null) {
                    hookActions(ubo);
                } else if (!ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
                        .getBoolean("ubo_removed", false)) {
                    installQuiet(ctx, UBO_XPI);
                }
            }, e -> uboChecked = false);
        }
    }

    static WebExtension find(List<WebExtension> list, String id) {
        if (list != null) for (WebExtension x : list) if (id.equals(x.id)) return x;
        return null;
    }

    private static boolean quiet = false;

    /** Install without asking (used for uBlock Origin on first run). */
    public static GeckoResult<WebExtension> installQuiet(Context ctx, String xpiUrl) {
        quiet = true;
        GeckoResult<WebExtension> r = runtime(ctx).getWebExtensionController()
                .install(xpiUrl, WebExtensionController.INSTALLATION_METHOD_MANAGER);
        r.accept(ext -> { quiet = false; if (ext != null) hookActions(ext); }, e -> quiet = false);
        return r;
    }

    /** Install after showing the permissions to the user (prompt is shown by InstallPrompt). */
    public static GeckoResult<WebExtension> install(Context ctx, String xpiUrl) {
        GeckoResult<WebExtension> r = runtime(ctx).getWebExtensionController()
                .install(xpiUrl, WebExtensionController.INSTALLATION_METHOD_MANAGER);
        r.accept(ext -> { if (ext != null) hookActions(ext); }, e -> { });
        return r;
    }

    /** Let an extension's toolbar button open its pop-up inside the browser screen. */
    public static void hookActions(WebExtension ext) {
        if (ext == null || ext.isBuiltIn) return;
        ext.setActionDelegate(new WebExtension.ActionDelegate() {
            @Override
            public void onBrowserAction(@NonNull WebExtension extension, @Nullable GeckoSession session,
                                        @NonNull WebExtension.Action action) {
                ACTIONS.put(extension.id, action);
            }

            @Nullable
            @Override
            public GeckoResult<GeckoSession> onTogglePopup(@NonNull WebExtension extension,
                                                           @NonNull WebExtension.Action action) {
                Listener l = listener;
                return l == null ? null : l.onExtensionPopup(extension);
            }

            @Nullable
            @Override
            public GeckoResult<GeckoSession> onOpenPopup(@NonNull WebExtension extension,
                                                         @NonNull WebExtension.Action action) {
                Listener l = listener;
                return l == null ? null : l.onExtensionPopup(extension);
            }
        });
    }

    /** Latest toolbar action of each extension (to "click" it from our menu). */
    public static final java.util.Map<String, WebExtension.Action> ACTIONS =
            java.util.Collections.synchronizedMap(new java.util.HashMap<>());

    private static final WebExtension.MessageDelegate HELPER = new WebExtension.MessageDelegate() {
        @Nullable
        @Override
        public GeckoResult<Object> onMessage(@NonNull String nativeApp, @NonNull Object message,
                                             @NonNull WebExtension.MessageSender sender) {
            if (message instanceof JSONObject) {
                Listener l = listener;
                JSONObject m = (JSONObject) message;
                if (l != null) App.MAIN.post(() -> l.onHelperMessage(m));
            }
            return null;
        }
    };

    /** Shows what an extension wants before installing it. */
    static class InstallPrompt implements WebExtensionController.PromptDelegate {
        @Nullable
        @Override
        public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(
                @NonNull WebExtension extension, @NonNull String[] permissions, @NonNull String[] origins,
                @NonNull String[] dataCollectionPermissions) {
            if (quiet || UBO_ID.equals(extension.id)) {
                return GeckoResult.fromValue(new WebExtension.PermissionPromptResponse(true, false, false));
            }
            Activity a = promptHost;
            if (a == null || a.isFinishing()) {
                return GeckoResult.fromValue(new WebExtension.PermissionPromptResponse(false, false, false));
            }
            GeckoResult<WebExtension.PermissionPromptResponse> r = new GeckoResult<>();
            StringBuilder sb = new StringBuilder();
            if (extension.metaData.description != null) sb.append(extension.metaData.description).append("\n\n");
            sb.append("Quyền cần cấp:");
            for (String p : permissions) sb.append("\n• ").append(p);
            if (origins.length > 0) {
                sb.append("\n• Đọc và sửa dữ liệu trên: ");
                sb.append(origins.length > 3 ? "nhiều trang web" : String.join(", ", origins));
            }
            App.MAIN.post(() -> new AlertDialog.Builder(a)
                    .setTitle("Cài \"" + extension.metaData.name + "\"?")
                    .setMessage(sb.toString())
                    .setPositiveButton("Cài", (d, w) -> r.complete(new WebExtension.PermissionPromptResponse(true, false, false)))
                    .setNegativeButton("Huỷ", (d, w) -> r.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                    .setOnCancelListener(d -> r.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                    .show());
            return r;
        }

        @Nullable
        @Override
        public GeckoResult<AllowOrDeny> onUpdatePrompt(@NonNull WebExtension extension, @NonNull String[] newPermissions,
                                                       @NonNull String[] newOrigins,
                                                       @NonNull String[] newDataCollectionPermissions) {
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }

        @Nullable
        @Override
        public GeckoResult<AllowOrDeny> onOptionalPrompt(@NonNull WebExtension extension, @NonNull String[] permissions,
                                                         @NonNull String[] origins,
                                                         @NonNull String[] dataCollectionPermissions) {
            return GeckoResult.fromValue(AllowOrDeny.ALLOW);
        }
    }
}
