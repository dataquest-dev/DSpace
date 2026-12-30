/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.discovery;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.solr.common.SolrInputDocument;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.content.Bitstream;
import org.dspace.content.Bundle;
import org.dspace.content.Item;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.discovery.indexobject.IndexableItem;
import org.dspace.util.SolrUtils;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Indexes the nearest end of an embargo of the item or of its files. The end of an embargo does not change the item,
 * so {@link SolrServiceImpl} needs this date to know that the item has to be indexed again.
 */
public class SolrServiceEmbargoEndPlugin implements SolrServiceIndexPlugin {

    public static final String EMBARGO_END_FIELD = "embargo_end_dt";

    private static final Logger log = LogManager.getLogger(SolrServiceEmbargoEndPlugin.class);

    @Autowired
    private ResourcePolicyService resourcePolicyService;

    @Override
    public void additionalIndex(Context context, IndexableObject indexableObject, SolrInputDocument document) {
        if (!(indexableObject instanceof IndexableItem)) {
            return;
        }
        Item item = ((IndexableItem) indexableObject).getIndexedObject();
        try {
            LocalDate embargoEnd = findNearestEmbargoEnd(context, item);
            if (embargoEnd != null) {
                document.addField(EMBARGO_END_FIELD,
                                  SolrUtils.getDateFormatter().format(embargoEnd.atStartOfDay(ZoneId.systemDefault())));
            }
        } catch (SQLException e) {
            log.error("Unable to find the end of the embargo of the item {}", item.getID(), e);
        }
    }

    private LocalDate findNearestEmbargoEnd(Context context, Item item) throws SQLException {
        List<UUID> ids = new ArrayList<>(List.of(item.getID()));
        for (Bundle bundle : item.getBundles()) {
            // A gap in the order of the files is null in the list
            bundle.getBitstreams().stream().filter(Objects::nonNull).map(Bitstream::getID).forEach(ids::add);
        }
        return resourcePolicyService.findNearestStartDate(context, ids, Constants.READ, LocalDate.now());
    }
}
