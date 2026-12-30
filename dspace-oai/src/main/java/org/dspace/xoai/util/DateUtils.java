/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.xoai.util;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * @author Lyncode Development Team (dspace at lyncode dot com)
 */
public class DateUtils {

    private static Logger log = LogManager.getLogger(DateUtils.class);

    // 2008, 2008-01, 2008-01-01 or 2008-01-01T00:00, what is missing is the first possible value, in UTC
    private static final DateTimeFormatter INCOMPLETE_DATE = new DateTimeFormatterBuilder()
        .appendPattern("uuuu[-MM[-dd['T'HH[:mm[:ss[.SSS]]]]]]")
        .parseDefaulting(ChronoField.MONTH_OF_YEAR, 1)
        .parseDefaulting(ChronoField.DAY_OF_MONTH, 1)
        .parseDefaulting(ChronoField.HOUR_OF_DAY, 0)
        .toFormatter().withResolverStyle(ResolverStyle.STRICT).withZone(ZoneOffset.UTC);

    /**
     * Default constructor
     */
    private DateUtils() { }

    /**
     * Format a Date object as a valid UTC Date String, per OAI-PMH guidelines
     * http://www.openarchives.org/OAI/openarchivesprotocol.html#DatestampsResponses
     *
     * @param date Instant object
     * @return UTC date string
     */
    public static String format(Instant date) {
        Instant truncated = date.truncatedTo(ChronoUnit.SECONDS);
        return DateTimeFormatter.ISO_INSTANT.format(truncated);
    }

    /**
     * Parse a string into a Date object. A date with a day or a time that does not exist, for example 2008-02-31,
     * is the first moment of its month. A string that is not a date is the current time.
     *
     * @param date string to parse
     * @return Date
     */
    public static Instant parse(String date) {
        // First try to parse as a full UTC date/time, e.g. 2008-01-01T00:00:00Z
        try {
            return Instant.parse(date);
        } catch (DateTimeParseException ex) {
            try {
                return INCOMPLETE_DATE.parse(date, Instant::from);
            } catch (DateTimeParseException e) {
                log.error(e.getMessage(), e);
                // without the day, 2008-02-31 is 2008-02
                if (date.length() > 7) {
                    return parse(date.substring(0, 7));
                }
            }
        }
        return Instant.now();
    }

    public static Instant parseFromSolrDate(String date) {
        Instant ret;
        try {
            ret = Instant.parse(date);
            return ret;
        } catch (DateTimeParseException e) {
            log.error(e.getMessage(), e);
        }
        return Instant.now();
    }
}
