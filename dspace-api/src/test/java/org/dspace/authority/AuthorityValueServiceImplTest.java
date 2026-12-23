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

import org.dspace.authority.orcid.Orcidv3AuthorityValue;
import org.dspace.core.Context;
import org.junit.Test;

/**
 * How {@link AuthorityValueServiceImpl#generate} reuses an authority of the same name for a value
 * without one (the authority consumer indexing an archived item).
 */
public class AuthorityValueServiceImplTest {

    private static final String NAME = "Bollini, Andrea";
    private static final String FIELD = "dc_contributor_author";
    private static final String IDENTIFIER = "0000-0002-9029-1854";

    /** The index holds {@code found} for any exact value; the switch is {@code disabled}. */
    private static class Index extends AuthorityValueServiceImpl {
        private final List<AuthorityValue> found;
        private final boolean disabled;

        Index(boolean disabled, AuthorityValue... found) {
            this.found = Arrays.asList(found);
            this.disabled = disabled;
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

        @Override
        protected boolean autoassignDisabled() {
            return disabled;
        }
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

    @Test
    public void reusesTheFirstOfTheSameNameByDefault() {
        // upstream: the first authority of the exact name, an ORCID one too
        assertEquals(IDENTIFIER, generated(new Index(false, person(IDENTIFIER), person("u-1"))));
    }

    @Test
    public void neverTakesAnAuthorityKeyedByAnOrcidIdWhenDisabled() {
        String id = generated(new Index(true, person(IDENTIFIER)));
        assertNotEquals(IDENTIFIER, id);
    }

    @Test
    public void neverTakesAnOrcidAuthorityWhenDisabled() {
        String id = generated(new Index(true, orcid("u-2", IDENTIFIER)));
        assertNotEquals("u-2", id);
    }

    @Test
    public void reusesAnAuthorityWithoutOrcidWhenDisabled() {
        assertEquals("u-1", generated(new Index(true, person(IDENTIFIER), orcid("u-2", IDENTIFIER),
                                                person("u-1"))));
    }

    @Test
    public void anIdentifierWithAnXIsAnOrcidId() {
        assertNotEquals("0000-0002-1694-233X",
                        generated(new Index(true, person("0000-0002-1694-233X"))));
    }
}
