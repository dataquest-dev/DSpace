/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.iiif.service;

import static org.junit.Assert.assertEquals;

import org.apache.solr.client.solrj.SolrQuery;
import org.junit.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class WordHighlightSolrSearchTest {

    @Test
    public void specialCharactersAreEscaped() {
        SolrQuery query = ReflectionTestUtils
            .invokeMethod(new WordHighlightSolrSearch(), "getSolrQuery", "a*)", "manifest\"");

        assertEquals("ocr_text:a\\*\\) AND manifest_url:\"manifest\\\"\"", query.getQuery());
    }
}
