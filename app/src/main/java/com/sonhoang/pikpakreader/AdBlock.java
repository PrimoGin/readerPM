package com.sonhoang.pikpakreader;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/** Small built-in host blocklist for common ad / tracker / popunder networks. */
public final class AdBlock {

    private AdBlock() { }

    private static final String[] HOSTS = {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
            "googletagmanager.com", "googletagservices.com", "adservice.google.com", "adnxs.com",
            "adsrvr.org", "amazon-adsystem.com", "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
            "scorecardresearch.com", "quantserve.com", "moatads.com", "pubmatic.com", "rubiconproject.com",
            "openx.net", "casalemedia.com", "smartadserver.com", "yieldmo.com", "adform.net",
            "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "onclickads.net",
            "onclkds.com", "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net",
            "trafficjunky.com", "adsterra.com", "adsterratools.com", "hilltopads.net", "clickadu.com",
            "plugrush.com", "trafficstars.com", "tsyndicate.com", "ero-advertising.com", "a-ads.com",
            "mgid.com", "revcontent.com", "zedo.com", "adcash.com", "adskeeper.com", "adspyglass.com",
            "realsrv.com", "magsrv.com", "pemsrv.com", "highperformanceformat.com", "profitablecpmrate.com",
            "displayvertising.com", "dtscout.com", "bidgear.com", "hotjar.com", "yandex.ru/ads",
            "mc.yandex.ru", "facebook.net", "connect.facebook.net", "ads.twitter.com", "static.ads-twitter.com",
    };

    public static boolean blocked(Uri u) {
        String host = u.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        String full = host + (u.getPath() == null ? "" : u.getPath());
        for (String h : HOSTS) {
            if (h.contains("/")) {
                if (full.startsWith(h)) return true;
            } else if (host.equals(h) || host.endsWith("." + h)) {
                return true;
            }
        }
        return false;
    }

    public static WebResourceResponse empty() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    /** CSS hiding typical ad containers, injected after each page load. */
    public static final String HIDE_CSS =
            "[id^='ad-'],[id^='ads-'],[class^='ad-'],[class*=' ad-'],[class*='adsbox'],[class*='ad-banner'],"
                    + "[class*='advert'],[id*='advert'],iframe[src*='ads'],ins.adsbygoogle,"
                    + "[class*='popunder'],[class*='sponsor']{display:none!important}";
}
