/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.harvest.ore;

import java.net.URI;
import java.net.URISyntaxException;

import org.apache.commons.lang3.StringUtils;
import org.dspace.content.crosswalk.CrosswalkException;

/**
 * Thrown when an ORE aggregated resource may not be fetched. It extends {@link CrosswalkException} so that
 * it travels through the existing crosswalk signatures without changing them.
 */
public class OreResourceRejectedException extends CrosswalkException {

    private static final String REDACTED_QUERY = "?[redacted]";
    private static final String REDACTED_PATH_PARAMETERS = ";[redacted]";

    private final RejectionReason reason;
    private final String url;

    public OreResourceRejectedException(RejectionReason reason, String url, String detail) {
        super(buildMessage(reason, url, detail));
        this.reason = reason;
        this.url = url;
    }

    public OreResourceRejectedException(RejectionReason reason, String url, String detail, Throwable cause) {
        super(buildMessage(reason, url, detail), cause);
        this.reason = reason;
        this.url = url;
    }

    public RejectionReason getReason() {
        return reason;
    }

    /**
     * @return the URL that was refused; for a redirect chain this is the offending hop, not the original URL
     */
    public String getUrl() {
        return url;
    }

    /**
     * @return the refused URL without credentials, query or fragment, which can hold presigned-URL signatures and
     *         tokens; use this one in log lines
     */
    public String getLoggableUrl() {
        return redact(url);
    }

    private static String buildMessage(RejectionReason reason, String url, String detail) {
        StringBuilder message = new StringBuilder("ORE resource rejected [").append(reason).append("]: ")
            .append(redact(url));
        if (detail != null && !detail.isEmpty()) {
            message.append(" (").append(detail).append(')');
        }
        return message.toString();
    }

    private static String redact(String url) {
        if (url == null) {
            return null;
        }
        try {
            URI uri = new URI(url);
            if (uri.getScheme() != null && uri.getHost() != null) {
                StringBuilder redacted = new StringBuilder(uri.getScheme()).append("://").append(uri.getHost());
                if (uri.getPort() >= 0) {
                    redacted.append(':').append(uri.getPort());
                }
                redacted.append(redactPathParameters(uri.getRawPath()));
                return uri.getRawQuery() == null ? redacted.toString() : redacted.append(REDACTED_QUERY).toString();
            }
        } catch (URISyntaxException e) {
            // not a URI, fall back to cutting the text below
        }
        // drop "user:password@" from the authority first, a password may itself contain one of the cut characters
        String withoutUserInfo = url.replaceFirst("^([^:/?#]+://)[^/?#]*@", "$1");
        int cut = StringUtils.indexOfAny(withoutUserInfo, '?', '#', ';');
        return cut < 0 ? withoutUserInfo : withoutUserInfo.substring(0, cut);
    }

    /**
     * Path parameters such as ";jsessionid=..." can carry a session token as well.
     */
    private static String redactPathParameters(String rawPath) {
        if (rawPath == null) {
            return "";
        }
        int semicolon = rawPath.indexOf(';');
        return semicolon < 0 ? rawPath : rawPath.substring(0, semicolon) + REDACTED_PATH_PARAMETERS;
    }
}
