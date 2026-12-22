package com.iwish.server;

/**
 * The main class of the JAR. Java does not start a class that extends
 * Application from a plain JAR, so this one starts ServerApp for it.
 */
public class Launcher {

    public static void main(String[] args) {
        ServerApp.main(args);
    }
}
