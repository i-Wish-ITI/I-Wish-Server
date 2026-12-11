package com.iwish.server.tools;

import com.iwish.server.net.ServerContext;
import com.iwish.server.net.SocketServerService;

/**
 * Testing only: starts the server core without the admin window, so the port can be checked
 * while the window card is still empty.
 */
public final class TestServer {

    public static void main(String[] args) throws Exception {
        ServerContext.install(new SocketServerService());
        ServerContext.service                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                ().start();
        System.out.println("listening on port " + ServerContext.service().getPort());
        System.out.println("press Enter to stop");
        System.in.read();
        ServerContext.service().stop();
        System.out.println("stopped");
    }
}
