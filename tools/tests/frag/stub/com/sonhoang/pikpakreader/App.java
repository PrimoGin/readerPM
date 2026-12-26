package com.sonhoang.pikpakreader;
final class App {
    static final java.util.concurrent.Executor MAIN_EXEC = Runnable::run;
    static final Main MAIN = new Main();
    static final class Main { void post(Runnable r) { r.run(); } }
}
