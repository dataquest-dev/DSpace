/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.submit.factory.impl;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.dspace.app.rest.exception.UnprocessableEntityException;
import org.dspace.content.Bitstream;
import org.dspace.content.Item;
import org.dspace.core.Constants;

/**
 * Utility class to list the uploaded files of a submission and to find one of them by its index in the upload section
 */
public class UploadedFileUtils {

    private UploadedFileUtils() {}

    /**
     * The files in the order in which they were uploaded. It stays the same when a file moves to the other bundle.
     */
    public static List<Bitstream> getFiles(Item item) {
        return Stream.of(Constants.CONTENT_BUNDLE_NAME, Constants.METADATA_BUNDLE_NAME)
                .flatMap(name -> item.getBundles(name).stream())
                .flatMap(bundle -> bundle.getBitstreams().stream())
                .sorted(Comparator.comparingInt(Bitstream::getSequenceID))
                .toList();
    }

    public static Bitstream findByIndex(Item item, String index) {
        List<Bitstream> files = getFiles(item);
        int fileIndex = Integer.parseInt(index);
        if (fileIndex < 0 || fileIndex >= files.size()) {
            throw new UnprocessableEntityException("There is no file with the index " + index);
        }
        return files.get(fileIndex);
    }
}
