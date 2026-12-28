/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.external;

import java.io.InputStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Mock the Openaire rest connector for unit testing<br>
 * will be resolved against static test json files
 * 
 * @author pgraca
 *
 */
public class MockOpenaireRestConnector extends OpenaireRestConnector {

    public MockOpenaireRestConnector(String url) {
        super(url);
    }

    @Override
    public JsonNode searchProjectByKeywords(int page, int size, String... keywords) {
        try {
            return new ObjectMapper().readTree(this.getClass().getResourceAsStream("openaire-projects.json"));
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public JsonNode searchProjectByIDAndFunder(String projectID, String projectFunder, int page, int size) {
        try {
            return new ObjectMapper().readTree(this.getClass().getResourceAsStream("openaire-project.json"));
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public JsonNode search(String path, int page, int size) {
        try {
            return new ObjectMapper().readTree(this.getClass().getResourceAsStream("openaire-no-projects.json"));
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public InputStream get(String file, String accessToken) {
        return this.getClass().getResourceAsStream("openaire-no-projects.json");
    }
}
