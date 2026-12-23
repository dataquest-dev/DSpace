/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.authority.indexer;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.dspace.AbstractDSpaceTest;
import org.dspace.authority.AuthorityValue;
import org.dspace.authority.orcid.Orcidv3AuthorityValue;
import org.dspace.authority.service.AuthorityValueService;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.authority.SolrAuthority;
import org.dspace.content.service.ItemService;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Test;

/**
 * A full authority reindex shares one cache by value: an author without an authority must not
 * take a namesake's ORCID authority from it when {@code orcid.authority.disable-autoassign} is on.
 */
public class DSpaceAuthorityIndexerTest extends AbstractDSpaceTest {

    private static final String NAME = "Bollini, Andrea";
    private static final String IDENTIFIER = "0000-0002-9029-1854";

    private final ConfigurationService configurationService =
        DSpaceServicesFactory.getInstance().getConfigurationService();
    private final Item item = mock(Item.class);
    private final AuthorityValue fresh = mock(AuthorityValue.class);
    private final DSpaceAuthorityIndexer indexer = new DSpaceAuthorityIndexer();

    @After
    public void restoreSwitch() {
        configurationService.setProperty(SolrAuthority.DISABLE_AUTOASSIGN_PROPERTY, false);
    }

    private static MetadataValue author(String authority) {
        MetadataValue value = mock(MetadataValue.class);
        when(value.getValue()).thenReturn(NAME);
        when(value.getAuthority()).thenReturn(authority);
        return value;
    }

    /** The keyed author first, its unkeyed namesake second; what each one gets. */
    private List<AuthorityValue> reindex(String key, AuthorityValue keyed) throws Exception {
        MetadataValue unkeyed = author(null);
        List<MetadataValue> authors = Arrays.asList(author(key), unkeyed);
        indexer.metadataFields = List.of("dc.contributor.author");
        indexer.itemService = mock(ItemService.class);
        indexer.authorityValueService = mock(AuthorityValueService.class);
        when(indexer.itemService.getMetadata(item, "dc", "contributor", "author", Item.ANY, false))
            .thenReturn(authors);
        when(indexer.authorityValueService.findByUID(any(), eq(key))).thenReturn(keyed);
        lenient().when(indexer.authorityValueService.generate(any(), isNull(), eq(NAME), any()))
                 .thenReturn(fresh);
        Map<String, AuthorityValue> cache = new HashMap<>();
        List<AuthorityValue> got = indexer.getAuthorityValues(null, item, cache);
        verify(got.get(1)).updateItem(null, item, unkeyed);
        return got;
    }

    private static AuthorityValue keyedByIdentifier() {
        AuthorityValue value = mock(AuthorityValue.class);
        lenient().when(value.getId()).thenReturn(IDENTIFIER);
        return value;
    }

    private static AuthorityValue orcidType() {
        Orcidv3AuthorityValue value = mock(Orcidv3AuthorityValue.class);
        lenient().when(value.getId()).thenReturn("4f3c2a1e-0000-4000-8000-000000000001");
        lenient().when(value.getOrcid_id()).thenReturn(IDENTIFIER);
        return value;
    }

    /** Switch off: the unkeyed namesake takes the cached authority (upstream). */
    @Test
    public void theNamesakeTakesTheCachedAuthorityByDefault() throws Exception {
        AuthorityValue keyed = keyedByIdentifier();
        assertEquals(Arrays.asList(keyed, keyed), reindex(IDENTIFIER, keyed));
    }

    /** Switch on: a cached authority keyed by an iD is not given to the namesake. */
    @Test
    public void theNamesakeDoesNotTakeACachedOrcidIdWhenDisabled() throws Exception {
        configurationService.setProperty(SolrAuthority.DISABLE_AUTOASSIGN_PROPERTY, true);
        AuthorityValue keyed = keyedByIdentifier();
        assertEquals(Arrays.asList(keyed, fresh), reindex(IDENTIFIER, keyed));
    }

    /** Switch on: a cached ORCID authority keyed by a UUID is not given to the namesake. */
    @Test
    public void theNamesakeDoesNotTakeACachedOrcidAuthorityWhenDisabled() throws Exception {
        configurationService.setProperty(SolrAuthority.DISABLE_AUTOASSIGN_PROPERTY, true);
        AuthorityValue keyed = orcidType();
        assertEquals(Arrays.asList(keyed, fresh), reindex("4f3c2a1e-0000-4000-8000-000000000001", keyed));
    }
}
