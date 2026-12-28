/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.submit.factory.impl;

import java.util.List;
import java.util.stream.Stream;

import org.dspace.app.rest.exception.UnprocessableEntityException;
import org.dspace.content.Bitstream;
import org.dspace.content.Item;
import org.dspace.core.Constants;

/**
 * Utility class to find an uploaded file by its index in the upload section
 */
public class UploadedFileUtils {

    private UploadedFileUtils() {}

    /**
     * The index counts the files in the order in which the upload section returns them: ORIGINAL, then METADATA.
     */
    public static Bitstream findByIndex(Item item, String index) {
        List<Bitstream> files = Stream.of(Constants.CONTENT_BUNDLE_NAME, Constants.METADATA_BUNDLE_NAME)
                .flatMap(name -> item.getBundles(name).stream())
                .flatMap(bundle -> bundle.getBitstreams().stream())
                .toList();
        int fileIndex = Integer.parseInt(index);
        if (fileIndex < 0 || fileIndex >= files.size()) {
            throw new UnprocessableEntityException("There is no file with the index " + index);
        }
        return files.get(fileIndex);
    }
}
