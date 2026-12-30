/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.submit.step.validation;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.Bitstream;
import org.dspace.content.Bundle;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ClarinServiceFactory;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.BundleService;
import org.dspace.content.service.ItemService;
import org.dspace.content.service.clarin.ClarinLicenseResourceMappingService;
import org.dspace.core.Constants;
import org.dspace.core.Context;

/**
 * The class for maintaining CMDI file in the right bundle.
 *
 * @author Milan Majchrak (milan.majchrak at dataquest.sk)
 */
public class CMDIFileBundleMaintainer {

    private static final String hasCMDYesOptionValue = "true";

    private static BundleService bundleService = ContentServiceFactory.getInstance().getBundleService();
    private static ItemService itemService = ContentServiceFactory.getInstance().getItemService();
    private static ClarinLicenseResourceMappingService clarinLicenseResourceMappingService =
            ClarinServiceFactory.getInstance().getClarinLicenseResourceMappingService();

    private CMDIFileBundleMaintainer() {}

    /**
     * If the admin has selected the option to upload the CMDI file, move the CMDI file from the ORIGINAL bundle
     * to the METADATA bundle and vice versa.
     *
     * @param context of the HTTP request or of the Testing context
     * @param item of the InProgressSubmission object
     * @param mdv of the 'local.hasCMDI' metadata
     */
    public static void updateCMDIFileBundle(Context context, Item item, List<MetadataValue> mdv)
            throws SQLException, AuthorizeException, IOException {
        List<Bundle> bundleMETADATA = itemService.getBundles(item, Constants.METADATA_BUNDLE_NAME);
        List<Bundle> bundleORIGINAL = itemService.getBundles(item, Constants.CONTENT_BUNDLE_NAME);

        String targetBundle = "";
        List<Bundle> bundleToProcess = null;

        if (!bundleMETADATA.isEmpty() && mdv.isEmpty()) {
            targetBundle = Constants.CONTENT_BUNDLE_NAME;
            bundleToProcess = bundleMETADATA;
        } else if (!bundleORIGINAL.isEmpty() && !mdv.isEmpty() &&
                StringUtils.equals(hasCMDYesOptionValue, mdv.get(0).getValue())) {
            targetBundle = Constants.METADATA_BUNDLE_NAME;
            bundleToProcess = bundleORIGINAL;
        }

        for (Bundle bundle : CollectionUtils.emptyIfNull(bundleToProcess)) {
            for (Bitstream bitstream : bundle.getBitstreams()) {
                if (!isCMDIFile(bitstream)) {
                    continue;
                }

                // change bundle only for cmdi file
                moveToBundle(context, item, bitstream, targetBundle);
                if (Constants.METADATA_BUNDLE_NAME.equals(targetBundle)) {
                    // only the files in the ORIGINAL bundle have a license
                    clarinLicenseResourceMappingService.detachLicenses(context, bitstream);
                }
            }
        }
    }

    /**
     * The CMDI files of the METADATA bundle. The bundle can have other files too, for example a METS manifest.
     */
    public static List<Bitstream> getCMDIFiles(Item item) {
        return item.getBundles(Constants.METADATA_BUNDLE_NAME).stream()
                .flatMap(bundle -> bundle.getBitstreams().stream())
                .filter(CMDIFileBundleMaintainer::isCMDIFile)
                .toList();
    }

    /**
     * Move the files that the user has renamed. A file that is not a CMDI file any more goes to the ORIGINAL bundle,
     * a new CMDI file goes to the METADATA bundle when the item has the option to upload it.
     *
     * @param cmdiFiles the CMDI files of the METADATA bundle before the change
     */
    public static void moveRenamedFiles(Context context, Item item, List<Bitstream> cmdiFiles)
            throws SQLException, AuthorizeException, IOException {
        // a supervisor can rename a file, but has no right to remove it from a bundle
        context.turnOffAuthorisationSystem();
        try {
            for (Bitstream bitstream : cmdiFiles) {
                if (!isCMDIFile(bitstream)) {
                    moveToBundle(context, item, bitstream, Constants.CONTENT_BUNDLE_NAME);
                }
            }
            List<MetadataValue> hasCMDI =
                    itemService.getMetadataByMetadataString(item, MetadataValidation.LOCAL_METADATA_HAS_CMDI);
            if (!hasCMDI.isEmpty()) {
                updateCMDIFileBundle(context, item, hasCMDI);
            }
        } finally {
            context.restoreAuthSystemState();
        }
    }

    private static boolean isCMDIFile(Bitstream bitstream) {
        return StringUtils.endsWithIgnoreCase(bitstream.getName(), ".cmdi");
    }

    private static void moveToBundle(Context context, Item item, Bitstream bitstream, String targetBundle)
            throws SQLException, AuthorizeException, IOException {
        List<Bundle> targetBundles = itemService.getBundles(item, targetBundle);
        Bundle target = targetBundles.isEmpty() ? bundleService.create(context, item, targetBundle)
                : targetBundles.get(0);
        bundleService.moveBitstreamToBundle(context, target, bitstream);
    }
}
