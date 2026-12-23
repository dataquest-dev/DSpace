/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.authority;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.dspace.AbstractDSpaceTest;
import org.dspace.authority.orcid.Orcidv3AuthorityValue;
import org.dspace.content.authority.SolrAuthority;
import org.dspace.core.Context;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.After;
import org.junit.Test;

/**
 * How {@link AuthorityValueServiceImpl#generate} reuses an authority of the same name for a value
 * without one (the authority consumer indexing an archived item).
 */
public class AuthorityValueServiceImplTest extends AbstractDSpaceTest {

    private static final String NAME = "Bollini, Andrea";
    private static final String FIELD = "dc_contributor_author";
    private static final String IDENTIFIER = "0000-0002-9029-1854";

    private final ConfigurationService configurationService =
        DSpaceServicesFactory.getInstance().getConfigurationService();

    /** The index holds {@code found} for any exact value. */
    private static class Index extends AuthorityValueServiceImpl {
        private final List<AuthorityValue> found;

        Index(AuthorityValue... found) {
            this.found = Arrays.asList(found);
        }

        @Override
        public List<AuthorityValue> findByExactValue(Context context, String field, String value) {
            return found;
        }

        @Override
        protected AuthorityValue generateRaw(String authorityKey, String content, String field) {
            AuthorityValue value = new PersonAuthorityValue();
            value.setValue(content);
            return value;
        }
    }

    @After
    public void restoreSwitch() {
        configurationService.setProperty(SolrAuthority.DISABLE_AUTOASSIGN_PROPERTY, false);
    }

    private void disableAutoassign() {
        configurationService.setProperty(SolrAuthority.DISABLE_AUTOASSIGN_PROPERTY, true);
    }

    private static AuthorityValue person(String id) {
        AuthorityValue value = new PersonAuthorityValue();
        value.setId(id);
        value.setValue(NAME);
        return value;
    }

    private static AuthorityValue orcid(String id, String orcidId) {
        Orcidv3AuthorityValue value = new Orcidv3AuthorityValue();
        value.setId(id);
        value.setValue(NAME);
        value.setOrcid_id(orcidId);
        return value;
    }

    private static String generated(Index index) {
        return index.generate(null, null, NAME, FIELD).getId();
    }

    /** A new authority: a UUID, and not the one found. */
    private static void assertFresh(String id, String found) {
        assertEquals(id, UUID.fromString(id).toString());
        assertNotEquals(found, id);
    }

    /** Switch off: the first authority of the exact name, an ORCID one too (upstream). */
    @Test
    public void reusesTheFirstOfTheSameNameByDefault() {
        assertEquals(IDENTIFIER, generated(new Index(person(IDENTIFIER), person("u-1"))));
    }

    /** Switch on: an authority keyed by an iD (also one ending in X) is not reused by name. */
    @Test
    public void neverTakesAnAuthorityKeyedByAnOrcidIdWhenDisabled() {
        disableAutoassign();
        assertFresh(generated(new Index(person(IDENTIFIER))), IDENTIFIER);
        assertFresh(generated(new Index(person("0000-0002-1694-233X"))), "0000-0002-1694-233X");
    }

    /** Switch on: an ORCID authority keyed by a UUID is not reused by name. */
    @Test
    public void neverTakesAnOrcidAuthorityWhenDisabled() {
        disableAutoassign();
        String found = UUID.randomUUID().toString();
        assertFresh(generated(new Index(orcid(found, IDENTIFIER))), found);
    }

    /** Switch on: the first authority of the name without an iD is reused. */
    @Test
    public void reusesAnAuthorityWithoutOrcidWhenDisabled() {
        disableAutoassign();
        assertEquals("u-1", generated(new Index(person(IDENTIFIER), orcid("u-2", IDENTIFIER),
                                                person("u-1"))));
    }
}
