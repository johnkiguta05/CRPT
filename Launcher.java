package com.alphamonitor;

/**
 * Workaround launcher for JavaFX apps packaged as a classpath fat-jar (via jpackage).
 *
 * When a class that directly extends javafx.application.Application is used as a jar's
 * Main-Class and launched via the classpath (not the module-path), the JavaFX runtime
 * refuses to start with: "Error: JavaFX runtime components are missing, and are required
 * to run this application." This happens even when the JavaFX jars are present on the
 * classpath, because JavaFX specifically checks how the entry point was invoked.
 *
 * The standard fix is to have a separate, non-Application main class that simply calls
 * into the real JavaFX Application class. This file should be set as app.mainclass /
 * --main-class for jpackage instead of MainApp directly.
 */
public class Launcher {
    public static void main(String[] args) {
        MainApp.main(args);
    }
}