/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.repository;

import static org.dspace.handle.external.Handle.restoreToken;

import java.io.IOException;
import java.lang.invoke.WrongMethodTypeException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.dspace.app.rest.exception.DSpaceBadRequestException;
import org.dspace.app.rest.exception.HandlePrefixNotChangedException;
import org.dspace.app.rest.exception.UnprocessableEntityException;
import org.dspace.app.rest.model.HandleRest;
import org.dspace.app.rest.model.patch.JsonValueEvaluator;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.Patch;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.DSpaceObject;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.DSpaceObjectService;
import org.dspace.core.Constants;
import org.dspace.core.Context;
import org.dspace.handle.Handle;
import org.dspace.handle.PIDCommunityConfiguration;
import org.dspace.handle.PIDConfiguration;
import org.dspace.handle.service.HandleClarinService;
import org.dspace.handle.service.HandleService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

/**
 * This is the repository responsible to manage Handle Rest object.
 *
 * @author Michaela Paurikova (michaela.paurikova at dataquest.sk)
 */
@Component(HandleRest.CATEGORY + "." + HandleRest.PLURAL_NAME)
public class HandleRestRepository extends  DSpaceRestRepository<HandleRest, Integer> {

    /**
     * log4j logger
     */
    private static Logger log = org.apache.logging.log4j.LogManager.getLogger(HandleRestRepository.class);

    @Autowired
    HandleClarinService handleClarinService;

    @Autowired
    HandleService handleService;

    /**
     * Find the handle corresponding to the given numeric ID
     * and create the handle rest.
     * The ID is a database key internal to DSpace.
     *
     * @param context DSpace context object
     * @param id      handle id
     * @return        handle rest
     */
    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public HandleRest findOne(Context context, Integer id) {
        Handle handle;
        try {
            // Find handle by id
            handle = handleClarinService.findByID(context, id);
        } catch (SQLException e) {
            throw new RuntimeException(e.getMessage(), e);
        }
        // Didn't find the handle
        if (Objects.isNull(handle)) {
            return null;
        }
        // Convert handle to handle rest
        return converter.toRest(handle, utils.obtainProjection());
    }

    /**
     * Retrieve all handles from the database
     * and create page of handle rest.
     *
     * @param context  DSpace context object
     * @param pageable pageable
     * @return         page of handle rest
     */
    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public Page<HandleRest> findAll(Context context, Pageable pageable) {
        try {
            // Get sorting request into the string variable
            String sortingColumnDefinition = null;
            // If the Pageable object has the sorting definition
            if (pageable.getSort().isSorted()) {
                sortingColumnDefinition = pageable.getSort().stream().iterator().next().getProperty();
            }

            // List of all founded handles
            List<Handle> handles = handleClarinService.findAll(context, sortingColumnDefinition);
            // Convert handles to page of handle rest
            return converter.toRestPage(handles, pageable, utils.obtainProjection());
        } catch (SQLException e) {
            throw new RuntimeException(e.getMessage(), e);
        }
    }

    /**
     * Delete handle by Id.
     *
     * @param context DSpace context object
     * @param id      handle id
     */
    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    protected void delete(Context context, Integer id) throws AuthorizeException {
        try {
            // Find handle
            Handle handle = handleClarinService.findByID(context, id);
            // Delete handle
            handleClarinService.delete(context, handle);
        } catch (SQLException e) {
            throw new RuntimeException("error while trying to delete " + HandleRest.NAME + " with id: " + id, e);
        }
    }

    /**
     * Create new external handle.
     *
     * @param context DSpace context object
     * @return        created handle as handle rest
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    protected HandleRest createAndReturn(Context context) throws AuthorizeException {
        HandleRest handleRest;
        try {
            // Get the Handle Rest object from the request
            handleRest = new ObjectMapper().readValue(
                    getRequestService().getCurrentRequest().getHttpServletRequest().getInputStream(),
                    HandleRest.class
            );
        } catch (IOException excIO) {
            throw new DSpaceBadRequestException("Error parsing request body", excIO);
        }

        Handle handle;
        try {
            // Is the handle or the url empty/null?
            if (StringUtils.isBlank(handleRest.getHandle()) || StringUtils.isBlank(handleRest.getUrl())) {
                throw new UnprocessableEntityException("Can not create handle. Required fields are empty.");
            }
            handle = handleClarinService.createExternalHandle(context, handleRest.getHandle(),
                   handleRest.getUrl(), handleRest.getDead(), handleRest.getDeadSince());
            // Save created handle
            handleClarinService.save(context, handle);
        } catch (SQLException e) {
            throw new RuntimeException
            ("Error while trying to create new Handle and update it", e);
        }
        // Convert handle to handle rest
        return converter.toRest(handle, utils.obtainProjection());
    }

    /**
     * Update existing handle.
     * Set global prefix.
     *
     * @param context             DSpace context object
     * @param request             http server request
     * @param apiCategory         api category
     * @param model               model
     * @param id                  handle id
     * @param patch               patch
     * @throws AuthorizeException if authorization error
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    protected void patch(Context context, HttpServletRequest request, String apiCategory, String model, Integer id,
                         Patch patch) throws AuthorizeException, SQLException {
        try {
            for (Operation operation : patch.getOperations()) {
                // Work only with replace operation
                if (!Objects.equals(operation.getOp(), "replace")) {
                    throw new WrongMethodTypeException("The operation method must be `replace`.");
                }

                switch (operation.getPath()) {
                    case "/updateHandle":
                        fetchHandleAndUpdate(context, operation, id);
                        break;
                    case "/setPrefix":
                        setHandlePrefix(context, operation);
                        break;
                    default:
                        throw new UnprocessableEntityException("Provided operation:"
                                + operation.getOp() + " is not supported");
                }
            }
        } catch (SQLException e) {
            throw new SQLException("Error while trying to patch handle");
        }
    }

    /* Created for LINDAT/CLARIAH-CZ (UFAL) */
    /**
     * Update all attributes of handle.
     * In case of request, handle is archived.
     *
     * @param context             DSpace context object
     * @param handleObject        handle object
     * @param newHandleStr        new string handle
     * @param handleDso           dspace object of handle
     * @param url                 new url of handle
     * @param archive             Do we want the handle archive or not?
     * @throws AuthorizeException if authorization error
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    private void updateHandle(Context context, Handle handleObject, String newHandleStr,
                              DSpaceObject handleDso, String url, boolean archive) throws AuthorizeException {
        // End update if handleObject is null
        if ( Objects.isNull(handleObject)) {
            log.warn("Could not find handle record for " + newHandleStr);
            return;
        }

        // Current string handle of handleObject
        String oldHandle = handleObject.getHandle();
        try {
            // HandleObject is internal, when it has not url
            if (handleClarinService.isInternalResource(handleObject) && !Objects.equals(newHandleStr, oldHandle)) {
                DSpaceObject dso = handleService.resolveToObject(context, oldHandle);
                if (Objects.nonNull(dso)) {
                    replaceHandleInMetadata(context, dso, oldHandle, newHandleStr, archive);
                }
            }

            // Update handleObject
            handleClarinService.update(context,handleObject, newHandleStr, url);

            // Archive handle
            if (archive) {
                // If new handle is not equals with old handle
                if (!Objects.equals(newHandleStr,oldHandle)) {
                    // Create url
                    String newUrl = handleClarinService.resolveToURL(context, newHandleStr);
                    // Create new handle for archiving without dspace object and save it
                    handleClarinService.createExternalHandle(context, oldHandle, newUrl);
                }
            }

            if (log.isDebugEnabled()) {
                log.debug("Updated handle with id: " + handleObject.getID() +
                        " and in case of its archiving its archiving.");
            }

        } catch (SQLException e) {
            throw new RuntimeException("Error while trying to update handle");
        }
    }

    /**
     * Replace the link with the old handle in dc.identifier.uri, the other identifiers stay. An item without such a
     * link gets the new one.
     *
     * @param context   DSpace context object
     * @param dso       object with the handle
     * @param oldHandle old handle
     * @param newHandle new handle
     * @param archive   whether the replaced link is kept in dc.identifier.other
     */
    private void replaceHandleInMetadata(Context context, DSpaceObject dso, String oldHandle, String newHandle,
                                         boolean archive) throws SQLException, AuthorizeException {
        DSpaceObjectService<DSpaceObject> dsoService =
            ContentServiceFactory.getInstance().getDSpaceObjectService(dso);
        String newLink = handleService.getCanonicalForm(newHandle);
        Pattern oldLinks = getLinkPattern(oldHandle);
        boolean replaced = false;
        for (MetadataValue uri : dsoService.getMetadata(dso, "dc", "identifier", "uri", Item.ANY)) {
            String oldLink = StringUtils.defaultString(uri.getValue());
            Matcher matcher = oldLinks.matcher(oldLink);
            if (!matcher.matches()) {
                continue;
            }
            uri.setValue(newLink + matcher.group("rest"));
            dsoService.setMetadataModified(dso);
            replaced = true;
            if (archive) {
                dsoService.addMetadata(context, dso, "dc", "identifier", "other", null, oldLink);
            }
        }
        if (!replaced && dso.getType() == Constants.ITEM) {
            dsoService.addMetadata(context, dso, "dc", "identifier", "uri", null, newLink);
        }
        dsoService.update(context, dso);
    }

    /**
     * The links of a handle: at a handle resolver or in a repository, whose address can be an older one. A part
     * identifier or a query can follow.
     */
    private Pattern getLinkPattern(String handle) {
        return Pattern.compile("(hdl:|info:hdl/|https?://hdl\\.handle\\.net/|https?://[^@?#]+/handle/|" +
            Pattern.quote(handleService.getCanonicalPrefix()) + ")" + Pattern.quote(handle) + "(?<rest>|[@?#].*)",
            Pattern.CASE_INSENSITIVE);
    }

    /**
     * Change prefix in all handles. Handles archived by an earlier change stay.
     *
     * @param context             DSpace context object
     * @param oldPrefix           old prefix
     * @param newPrefix           new prefix
     * @param archive             Do wa want to archive all handles with old prefix?
     * @throws AuthorizeException if authorization error
     */
    @PreAuthorize("hasAuthority('ADMIN')")
    private void changePrefixInExistingHandles( Context context, String oldPrefix,
                                     String newPrefix, boolean archive) throws AuthorizeException, SQLException {
        try {
            List<Handle> handles = handleClarinService.findAll(context);
            // The database does not allow two handles that differ only by case
            Set<String> existingHandles = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            handles.forEach(handle -> existingHandles.add(handle.getHandle()));
            List<Handle> handlesToChange = new ArrayList<>();
            for (Handle handleObject : handles) {
                if (!StringUtils.startsWith(handleObject.getHandle(), oldPrefix + "/")) {
                    continue;
                }
                String newHandleStr = newPrefix + handleObject.getHandle().substring(oldPrefix.length());
                if (!existingHandles.contains(newHandleStr)) {
                    handlesToChange.add(handleObject);
                } else if (handleClarinService.isInternalResource(handleObject)) {
                    throw new HandlePrefixNotChangedException("exists", newHandleStr);
                }
            }
            if (handlesToChange.isEmpty()) {
                throw new HandlePrefixNotChangedException("unknown", oldPrefix);
            }

            for (Handle handleObject : handlesToChange) {
                String newHandleStr = newPrefix + handleObject.getHandle().substring(oldPrefix.length());
                updateHandle(context, handleObject, newHandleStr,
                        handleObject.getDSpaceObject(), handleObject.getUrl(), archive);
            }
        } catch (SQLException e) {
            throw new SQLException("Error while trying to change prefix in existing handles");
        }
    }

    /**
     * Update the Handle which is identified by id. The new Handle data is loaded from the Operation.
     * @param context of the DSpace object
     * @param operation stores the new Handle data
     * @param id of the updating Handle
     * @throws SQLException database error
     * @throws AuthorizeException the current user doesn't have the rights for updating Handle
     */
    private void fetchHandleAndUpdate(Context context, Operation operation, Integer id)
            throws SQLException, AuthorizeException {
        // Update handle or url in handle object
        // Find handle
        Handle handleObject = handleClarinService.findByID(context, id);
        // Get value from operation
        if (Objects.isNull(operation.getValue()) || Objects.isNull(handleObject)) {
            return;
        }

        JsonNode jsonNodeUrl = null;
        JsonNode jsonNodeHandle = null;
        JsonNode jsonNodeArchive = null;
        JsonValueEvaluator jsonValEvaluator = (JsonValueEvaluator) operation.getValue();
        JsonNode jsonNodes = jsonValEvaluator.getValueNode();

        // New handle entered by admin
        if (jsonNodes.get("handle") != null) {
            jsonNodeHandle = jsonNodes.get("handle");
        }
        // New url entered by admin
        if (jsonNodes.get("url") != null) {
            jsonNodeUrl = jsonNodes.get("url");
        }
        // Do we want to archive the handle?
        if (jsonNodes.get("archive") != null) {
            jsonNodeArchive = jsonNodes.get("archive");
        }

        if (StringUtils.isBlank(jsonNodeHandle.asText()) ||
              StringUtils.isBlank(jsonNodeUrl.asText()) ||
              StringUtils.isBlank(jsonNodeArchive.asText())) {
            throw new UnprocessableEntityException(
                    "Cannot load JsonNode value from the operation: " + operation.getPath());
        }

        // Update handle based on obtained values from json nodes
        this.updateHandle(context, handleObject, jsonNodeHandle.asText(),
                handleObject.getDSpaceObject(), restoreToken(jsonNodeUrl.asText(), handleObject.getUrl()),
                jsonNodeArchive.asBoolean());
    }

    /**
     * Change the prefix of all Handles where it is used. The new prefix must be in the configuration first, otherwise
     * new objects would still get the old one.
     * @param context DSpace context object
     * @param operation contains the old prefix and new prefix
     * @throws SQLException database error
     * @throws AuthorizeException the current user cannot chang the prefix
     */
    private void setHandlePrefix(Context context, Operation operation) throws SQLException, AuthorizeException {

        if (Objects.isNull(operation.getValue())) {
            return;
        }

        JsonNode jsonNodeNewPrefix = null;
        JsonNode jsonNodeOldPrefix = null;
        JsonNode jsonNodeArchive = null;
        JsonValueEvaluator jsonValEvaluator = (JsonValueEvaluator) operation.getValue();
        JsonNode jsonNodes = jsonValEvaluator.getValueNode();

        // New prefix
        if (jsonNodes.get("newPrefix") != null) {
            jsonNodeNewPrefix = jsonNodes.get("newPrefix");
        }
        // Old prefix
        if (jsonNodes.get("oldPrefix") != null) {
            jsonNodeOldPrefix = jsonNodes.get("oldPrefix");
        }
        // Do we want to archive all handles with old prefix?
        if (jsonNodes.get("archive") != null) {
            jsonNodeArchive = jsonNodes.get("archive");
        }

        if (StringUtils.isBlank(jsonNodeNewPrefix.asText()) ||
            StringUtils.isBlank(jsonNodeOldPrefix.asText()) ||
            StringUtils.isBlank(jsonNodeArchive.asText())) {
            throw new UnprocessableEntityException(
                "Cannot load JsonNode value from the operation: " + operation.getPath());
        }

        checkPrefixConfiguration(jsonNodeOldPrefix.asText(), jsonNodeNewPrefix.asText());

        // Changing prefix in existing handles with the old prefix to the new prefix
        // In case of request they are archived
        this.changePrefixInExistingHandles(context, jsonNodeOldPrefix.asText(),
                jsonNodeNewPrefix.asText(), jsonNodeArchive.asBoolean());
    }

    private void checkPrefixConfiguration(String oldPrefix, String newPrefix) {
        // The prefix ends before the first slash of a handle
        if (oldPrefix.contains("/")) {
            throw new HandlePrefixNotChangedException("unknown", oldPrefix);
        }
        Collection<PIDCommunityConfiguration> communityConfigurations =
            MapUtils.emptyIfNull(PIDConfiguration.getInstance().getPIDCommunityConfigurations()).values();
        for (PIDCommunityConfiguration configuration : communityConfigurations) {
            String prefix = configuration.getPrefix();
            if (configuration.isEpic() && (prefix.equals(oldPrefix) || prefix.equals(newPrefix))) {
                throw new HandlePrefixNotChangedException("epic", prefix);
            }
        }

        Set<String> configuredPrefixes = communityConfigurations.stream()
            .map(PIDCommunityConfiguration::getPrefix).collect(Collectors.toSet());
        configuredPrefixes.add(handleService.getPrefix());
        if (configuredPrefixes.contains(oldPrefix)) {
            throw new HandlePrefixNotChangedException("configuration", oldPrefix, newPrefix);
        }
        if (!configuredPrefixes.contains(newPrefix)) {
            throw new HandlePrefixNotChangedException("new-prefix", newPrefix);
        }
    }

    @Override
    public Class<HandleRest> getDomainClass() {
        return HandleRest.class;
    }
}
