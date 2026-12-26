package com.sonhoang.pikpakreader;
final class NetLog {
    static final java.util.List<String> LINES = new java.util.concurrent.CopyOnWriteArrayList<>();
    static void add(String l) { LINES.add(l); System.out.println("  log: " + l); }
    static void now(String k, String l) { add(l); }
}
