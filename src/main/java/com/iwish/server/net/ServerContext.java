package com.iwish.server.net;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/** Holds the one ServerService the admin window talks to. */
public final class ServerContext {

    private static volatile ServerService service = new PlaceholderServerService();

    private ServerContext() {
    }

    public static ServerService service() {
        return service;
    }

    /** Call once, before the window opens, with the real server. */
    public static void install(ServerService real) {
        service = real;
    }

    /** The PC's LAN IPv4 address that clients should type (falls back to 127.0.0.1). */
    public static String lanAddress() {
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback() || nic.isVirtual()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception e) {
            // fall through to the loopback address
        }
        return "127.0.0.1";
    }
}
