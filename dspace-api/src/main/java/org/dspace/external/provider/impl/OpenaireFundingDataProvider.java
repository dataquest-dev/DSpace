/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.external.provider.impl;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.dspace.content.dto.MetadataValueDTO;
import org.dspace.external.OpenaireRestConnector;
import org.dspace.external.model.ExternalDataObject;
import org.dspace.external.provider.AbstractExternalDataProvider;
import org.dspace.importer.external.metadatamapping.MetadataFieldConfig;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * This class is the implementation of the ExternalDataProvider interface that
 * will deal with the Openaire External Data lookup
 * 
 * @author paulo-graca
 */
public class OpenaireFundingDataProvider extends AbstractExternalDataProvider {

    private static Logger log = org.apache.logging.log4j.LogManager.getLogger(OpenaireFundingDataProvider.class);

    /**
     * GrantAgreement prefix
     */
    protected static final String PREFIX = "info:eu-repo/grantAgreement";

    private static final String TITLE = "dcTitle";
    private static final String SUBJECT = "dcSubject";
    private static final String AWARD_URI = "awardURI";
    private static final String FUNDER_NAME = "funderName";
    private static final String SPATIAL = "coverageSpatial";
    private static final String AWARD_NUMBER = "awardNumber";
    private static final String FUNDER_ID = "funderIdentifier";
    private static final String FUNDING_STREAM = "fundingStream";
    private static final String TITLE_ALTERNATIVE = "titleAlternative";

    /**
     * rows default limit
     */
    protected static final int LIMIT_DEFAULT = 10;

    /**
     * Openaire refuses larger pages
     */
    private static final int LIMIT_MAX = 100;

    /**
     * Openaire reads these words as operators, unless they are in quotes
     */
    private static final Pattern OPERATORS = Pattern.compile("(?<!\\S)(AND|OR|NOT|\\S*[()]\\S*)(?!\\S)");

    /**
     * Source identifier (defined in beans)
     */
    protected String sourceIdentifier;

    /**
     * Connector to handle token and requests
     */
    protected OpenaireRestConnector connector;

    protected Map<String, MetadataFieldConfig> metadataFields;

    public void init() throws IOException {}

    @Override
    public String getSourceIdentifier() {
        return sourceIdentifier;
    }

    @Override
    public Optional<ExternalDataObject> getExternalDataObject(String id) {

        // we use base64 encoding in order to use slashes / and other
        // characters that must be escaped for the <:entry-id>
        String decodedId = new String(Base64.getDecoder().decode(id));
        if (!isValidProjectURI(decodedId)) {
            log.error("Invalid ID for OpenaireFunding - " + id);
            return Optional.empty();
        }
        // the code is not unique and Openaire ignores an empty funder
        return getProjects(searchByProjectURI(decodedId)).stream()
                .filter(project -> project.getId().equals(id)).findFirst();
    }

    @Override
    public List<ExternalDataObject> searchExternalDataObjects(String query, int start, int limit) {

        // ensure we have a positive > 0 limit
        if (limit < 1) {
            limit = LIMIT_DEFAULT;
        }
        if (limit > LIMIT_MAX) {
            throw new IllegalArgumentException("The maximum number of results to retrieve cannot exceed 100.");
        }

        // Openaire uses pages and first page starts with 1
        int page = (start / limit) + 1;

        return getProjects(searchByQuery(query, page, limit));
    }

    /**
     * Searches the query as a plain text.
     * @return Openaire Response, null if there is nothing to search or Openaire does not answer
     */
    private JsonNode searchByQuery(String query, int page, int size) {
        String text = StringUtils.normalizeSpace(query.replace('"', ' '));
        if (text.isEmpty()) {
            return null;
        }
        text = OPERATORS.matcher(text).replaceAll("\"$1\"");
        return connector.searchProjectByKeywords(page, size, encodeValue(text));
    }

    private List<ExternalDataObject> getProjects(JsonNode response) {
        List<ExternalDataObject> projects = new ArrayList<>();
        if (response != null) {
            for (JsonNode project : response.path("results")) {
                projects.add(new ExternalDataObjectBuilder(project)
                        .setId(generateProjectURI(project))
                        .setSource(sourceIdentifier)
                        .build());
            }
        }
        return projects;
    }

    @Override
    public boolean supports(String source) {
        return StringUtils.equalsIgnoreCase(sourceIdentifier, source);
    }

    @Override
    public int getNumberOfResults(String query) {
        JsonNode response = searchByQuery(query, 1, 1);
        return response == null ? 0 : response.path("header").path("numFound").asInt();
    }

    /**
     * Generic setter for the sourceIdentifier
     * 
     * @param sourceIdentifier The sourceIdentifier to be set on this
     *                         OpenaireFunderDataProvider
     */
    @Autowired(required = true)
    public void setSourceIdentifier(String sourceIdentifier) {
        this.sourceIdentifier = sourceIdentifier;
    }

    public OpenaireRestConnector getConnector() {
        return connector;
    }

    /**
     * Generic setter for OpenaireRestConnector
     * 
     * @param connector
     */
    @Autowired(required = true)
    public void setConnector(OpenaireRestConnector connector) {
        this.connector = connector;
    }

    /**
     * 
     * @param projectURI from type
     *                   info:eu-repo/grantAgreement/FCT/3599-PPCDT/82130/PT
     * @return Openaire Response
     */
    public JsonNode searchByProjectURI(String projectURI) {
        String[] splittedURI = projectURI.replaceAll(PREFIX, "").split("/");
        return connector.searchProjectByIDAndFunder(splittedURI[3], splittedURI[1], 1, LIMIT_MAX);
    }

    /**
     * Validates if the project has the correct format
     * 
     * @param projectURI
     * @return true if the URI is valid
     */
    private static boolean isValidProjectURI(String projectURI) {
        return Pattern.matches(PREFIX + "/.+/.+/.*", projectURI);
    }

    /**
     * This method returns an URI based on Openaire 3.0 guidelines
     * https://guidelines.openaire.eu/en/latest/literature/field_projectid.html that
     * can be used as an ID if is there any missing part, that part it will be
     * replaced by the character '+'
     * 
     * @param project
     * @return String with an URI like: info:eu-repo/grantAgreement/EC/FP7/244909
     */
    private static String generateProjectURI(JsonNode project) {
        JsonNode funder = project.path("funding").path("funder");

        return String.format("%s/%s/%s/%s/%s", PREFIX,
                encodeURIPart(funder.path("shortname")),
                encodeURIPart(getFundingLevel(project).path("name")),
                encodeURIPart(project.path("code")),
                encodeURIPart(funder.path("jurisdiction").path("code")));
    }

    private static String encodeURIPart(JsonNode value) {
        return StringUtils.isBlank(value.textValue()) ? "+" : encodeValue(value.textValue());
    }

    /**
     * @return the most specific funding level of the project, a missing node if there is none
     */
    private static JsonNode getFundingLevel(JsonNode project) {
        for (String level : List.of("level2", "level1", "level0")) {
            JsonNode funding = project.path("funding").path(level);
            if (funding.isObject()) {
                return funding;
            }
        }
        return MissingNode.getInstance();
    }

    /**
     * @return the title of the project, or its acronym or code if it has none
     */
    private static JsonNode getTitle(JsonNode project) {
        for (String field : List.of("title", "acronym")) {
            if (StringUtils.isNotBlank(project.path(field).textValue())) {
                return project.path(field);
            }
        }
        return project.path("code");
    }

    private static String encodeValue(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.toString());
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    public Map<String, MetadataFieldConfig> getMetadataFields() {
        return metadataFields;
    }

    public void setMetadataFields(Map<String, MetadataFieldConfig> metadataFields) {
        this.metadataFields = metadataFields;
    }

    /**
     * Openaire Funding External Data Builder Class
     * 
     * @author pgraca
     */
    public class ExternalDataObjectBuilder {

        private ExternalDataObject externalDataObject;

        public ExternalDataObjectBuilder(JsonNode project) {
            this.externalDataObject = new ExternalDataObject();

            JsonNode funder = project.path("funding").path("funder");
            this.addMetadata(FUNDER_NAME, funder.path("name"));
            // Funder Id - convert it to an urn
            if (funder.path("id").isTextual()) {
                this.addMetadata(metadataFields.get(FUNDER_ID), "urn:openaire:" + funder.path("id").textValue());
            }
            this.addMetadata(SPATIAL, funder.path("jurisdiction").path("code"));
            this.addMetadata(FUNDING_STREAM, getFundingLevel(project).path("description"));

            this.addMetadata(TITLE, getTitle(project));
            this.setDisplayValue(getTitle(project).textValue());
            this.setValue(getTitle(project).textValue());
            this.addMetadata(AWARD_NUMBER, project.path("code"));
            this.addMetadata(AWARD_URI, project.path("websiteUrl"));
            this.addMetadata(TITLE_ALTERNATIVE, project.path("acronym"));
            this.addMetadata(SUBJECT, project.path("keywords"));
        }

        private void addMetadata(String field, JsonNode value) {
            if (StringUtils.isNotBlank(value.textValue())) {
                this.addMetadata(metadataFields.get(field), value.textValue());
            }
        }

        /**
         * Set the external data source
         * 
         * @param source
         * @return ExternalDataObjectBuilder
         */
        public ExternalDataObjectBuilder setSource(String source) {
            this.externalDataObject.setSource(source);
            return this;
        }

        /**
         * Set the external data display name
         * 
         * @param displayName
         * @return ExternalDataObjectBuilder
         */
        public ExternalDataObjectBuilder setDisplayValue(String displayName) {
            this.externalDataObject.setDisplayValue(displayName);
            return this;
        }

        /**
         * Set the external data value
         * 
         * @param value
         * @return ExternalDataObjectBuilder
         */
        public ExternalDataObjectBuilder setValue(String value) {
            this.externalDataObject.setValue(value);
            return this;
        }

        /**
         * Set the external data id
         * 
         * @param id
         * @return ExternalDataObjectBuilder
         */
        public ExternalDataObjectBuilder setId(String id) {
            // we use base64 encoding in order to use slashes / and other
            // characters that must be escaped for the <:entry-id>
            String base64Id = Base64.getEncoder().encodeToString(id.getBytes());
            this.externalDataObject.setId(base64Id);
            return this;
        }

        public ExternalDataObjectBuilder addMetadata(MetadataFieldConfig metadataField, String value) {
            this.externalDataObject.addMetadata(new MetadataValueDTO(metadataField.getSchema(),
                                                                     metadataField.getElement(),
                                                                     metadataField.getQualifier(), null, value));
            return this;
        }

        /**
         * Build the External Data
         * 
         * @return ExternalDataObject
         */
        public ExternalDataObject build() {
            return this.externalDataObject;
        }
    }

}