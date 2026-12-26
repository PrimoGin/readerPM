package androidx.webkit;
public final class ProxyConfig {
    public static final String MATCH_HTTPS = "https", MATCH_ALL_SCHEMES = "*";
    public static final class Builder {
        public Builder addProxyRule(String r, String s) { return this; }
        public Builder addDirect(String s) { return this; }
        public Builder addBypassRule(String r) { return this; }
        public ProxyConfig build() { return new ProxyConfig(); }
    }
}
