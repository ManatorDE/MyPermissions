package de.manator.mypermissions.web;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Finds out who sent a request through a reverse proxy. Everybody can claim to be a proxy and to send a
 * request for somebody else, so only the proxies from the config.yml are believed.
 */
class TrustedProxies {

    private static final Pattern IPV4 = Pattern.compile("(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}");
    private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F.]*:[0-9a-fA-F:.]*");

    /**
     * Some proxies also send the port, which is different for every connection
     */
    private static final Pattern WITH_PORT = Pattern.compile("\\[(.*)](?::\\d+)?|([^:]*):\\d+");

    private final Set<String> proxies = new HashSet<>();

    /**
     * @param setting The IP addresses of the proxies, separated by commas
     * @param logger  Gets a warning for everything else
     */
    TrustedProxies(String setting, Logger logger) {
        for (String entry : setting.split(",")) {
            String address = parse(entry);
            if (address != null) {
                proxies.add(address);
            } else if (!entry.isBlank()) {
                logger.log(Level.WARNING, "\"{0}\" in Web-Trusted-Proxies in the config.yml is ignored, because it is not an IP address.", entry.trim());
            }
        }
    }

    /**
     * Finds the address of a client. Every proxy adds the address it got the request from to the end of
     * the list. What is further in front than the first unknown address can be made up.
     *
     * @param sender    The address that opened the connection
     * @param forwarded The header X-Forwarded-For, null if there is none
     * @return The last address that isn't a trusted proxy
     */
    String findClient(String sender, String forwarded) {
        String client = sender;
        String[] addresses = forwarded == null ? new String[0] : forwarded.split(",");
        for (int i = addresses.length - 1; i >= 0 && proxies.contains(client); i--) {
            String address = parse(addresses[i]);
            if (address == null) {
                break;
            }
            client = address;
        }
        return client;
    }

    /**
     * Brings an IP address into the form that the web server uses. Names are not looked up.
     *
     * @return The address or null if it isn't one
     */
    private static String parse(String text) {
        String address = text.trim();
        var withPort = WITH_PORT.matcher(address);
        if (withPort.matches()) {
            address = withPort.group(1) != null ? withPort.group(1) : withPort.group(2);
        }
        if (!IPV4.matcher(address).matches() && !IPV6.matcher(address).matches()) {
            return null;
        }
        try {
            InetAddress parsed = InetAddress.getByName(address);
            return parsed.isLoopbackAddress() ? "127.0.0.1" : parsed.getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
