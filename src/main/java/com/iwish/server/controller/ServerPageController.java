package com.iwish.server.controller;

/**
 * Base class of the four server pages (Dashboard, Clients, Catalog, Logs), same idea as the client's PageController.
 * The shell asks a page for its title and subtitle, then calls refresh() every time the page is shown.
 */
public abstract class ServerPageController {

    /** Big title in the top bar. */
    public abstract String title();

    /** Grey line under the title. */
    public abstract String subtitle();

    /**
     * Reloads the page. Called on the JavaFX thread; any database call must be moved to a
     * background thread (Fx.async) and the result shown with Platform.runLater.
     */
    public abstract void refresh();

    /** Called by the shell once per second on the JavaFX thread. No database work here. */
    public void tick() {
    }

    /** True when the shell should also call refresh() every 10 seconds while this page is open. */
    public boolean refreshesPeriodically() {
        return false;
    }
}
