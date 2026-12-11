package com.restorexpro.app;

/**
 * Non-Application launcher wrapper required for shaded/classpath packaging and jpackage compatibility.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        RestoreXProApp.main(args);
    }
}
