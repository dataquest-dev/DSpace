/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.submit.step;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.dspace.app.rest.exception.UnprocessableEntityException;
import org.dspace.app.rest.model.MetadataValueRest;
import org.dspace.app.rest.model.patch.MoveOperation;
import org.dspace.app.rest.model.patch.Operation;
import org.dspace.app.rest.model.patch.RemoveOperation;
import org.dspace.app.rest.model.step.DataDescribe;
import org.dspace.app.rest.submit.AbstractProcessingStep;
import org.dspace.app.rest.submit.SubmissionService;
import org.dspace.app.rest.submit.factory.PatchOperationFactory;
import org.dspace.app.rest.submit.factory.impl.PatchOperation;
import org.dspace.app.rest.utils.ContextUtil;
import org.dspace.app.util.ACL;
import org.dspace.app.util.DCInput;
import org.dspace.app.util.DCInputSet;
import org.dspace.app.util.DCInputsReader;
import org.dspace.app.util.DCInputsReaderException;
import org.dspace.app.util.SubmissionStepConfig;
import org.dspace.authorize.AuthorizeException;
import org.dspace.content.InProgressSubmission;
import org.dspace.content.Item;
import org.dspace.content.MetadataValue;
import org.dspace.content.RelationshipMetadataService;
import org.dspace.content.authority.Choices;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.core.Context;
import org.dspace.core.Utils;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.springframework.util.CollectionUtils;

/**
 * Describe step for DSpace Spring Rest. Expose and allow patching of the in progress submission metadata. It is
 * configured via the config/submission-forms.xml file
 *
 * @author Luigi Andrea Pascarelli (luigiandrea.pascarelli at 4science.it)
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 */
public class DescribeStep extends AbstractProcessingStep {

    public static final String KEY_VALUE_SEPARATOR = "=>";

    private static final Logger log = org.apache.logging.log4j.LogManager.getLogger(DescribeStep.class);

    // Input reader for form configuration
    private DCInputsReader inputReader;
    // Configuration service
    private final ConfigurationService configurationService =
            DSpaceServicesFactory.getInstance().getConfigurationService();

    private RelationshipMetadataService relationshipMetadataService =
        ContentServiceFactory.getInstance().getRelationshipMetadataService();

    public DescribeStep() throws DCInputsReaderException {
        inputReader = new DCInputsReader();
    }

    @Override
    public DataDescribe getData(SubmissionService submissionService, InProgressSubmission obj,
            SubmissionStepConfig config) {
        DataDescribe data = new DataDescribe();
        try {
            DCInputSet inputConfig = inputReader.getInputsByFormName(config.getId());
            readField(obj, config, data, inputConfig);
        } catch (DCInputsReaderException e) {
            log.error(e.getMessage(), e);
        }
        return data;
    }

    private void readField(InProgressSubmission obj, SubmissionStepConfig config, DataDescribe data,
                           DCInputSet inputConfig) throws DCInputsReaderException {
        List<String> documentTypeValueList = new ArrayList<>();
        List<String> typeBindFields = Arrays.asList(
                configurationService.getArrayProperty("submit.type-bind.field", new String[0]));

        for (String typeBindField : typeBindFields) {
            String typeBFKey = typeBindField;
            if (typeBindField.contains(KEY_VALUE_SEPARATOR)) {
                String[] parts = typeBindField.split(KEY_VALUE_SEPARATOR);
                // Get the second part of the split - the metadata field
                typeBFKey = parts[1];
            }
            List<MetadataValue> documentType = itemService.getMetadataByMetadataString(obj.getItem(), typeBFKey);
            if (documentType.size() > 0) {
                documentTypeValueList.add(documentType.get(0).getValue());
            }
        }

        // Get list of all field names (including qualdrop names) allowed for this dc.type
        List<String> allowedFieldNames = new ArrayList<>();

        if (CollectionUtils.isEmpty(documentTypeValueList)) {
            // If no dc.type is set, we allow all fields
            allowedFieldNames.addAll(inputConfig.populateAllowedFieldNames(null));
        } else {
            documentTypeValueList.forEach(documentTypeValue -> {
                allowedFieldNames.addAll(inputConfig.populateAllowedFieldNames(documentTypeValue));
            });
        }

        // Loop input rows and process submitted metadata
        for (DCInput[] row : inputConfig.getFields()) {
            for (DCInput input : row) {
                List<String> fieldsName = new ArrayList<String>();
                if (input.isQualdropValue()) {
                    for (Object qualifier : input.getPairs()) {
                        fieldsName.add(input.getFieldName() + "." + (String) qualifier);
                    }
                } else {
                    String fieldName = input.getFieldName();
                    if (fieldName != null) {
                        fieldsName.add(fieldName);
                    }
                }


                for (String fieldName : fieldsName) {
                    List<MetadataValue> mdv = itemService.getMetadataByMetadataString(obj.getItem(),
                                                                                      fieldName);
                    // Use default value if the input type is dropdown and has defined a default value
                    if (CollectionUtils.isEmpty(mdv) && input.isDropdownValue() && input.hasDefaultValue()) {
                        Context context = ContextUtil.obtainCurrentRequestContext();
                        try {
                            MetadataValue mv = itemService.addMetadata(context, obj.getItem(), input.getSchema(),
                                    input.getElement(), input.getQualifier(), Item.ANY, input.getDefaultValue());
                            mdv.add(mv);
                        } catch (SQLException e) {
                            log.error("Cannot create a metadata value object with the default value, because: " +
                                    "{}", e.getMessage());
                            throw new RuntimeException(e);
                        }
                    }
                    for (MetadataValue md : mdv) {
                        MetadataValueRest dto = new MetadataValueRest();
                        dto.setAuthority(md.getAuthority());
                        dto.setConfidence(md.getConfidence());
                        dto.setLanguage(md.getLanguage());
                        dto.setPlace(md.getPlace());
                        dto.setValue(md.getValue());

                        String[] metadataToCheck = Utils.tokenize(md.getMetadataField().toString());
                        if (data.getMetadata().containsKey(
                            Utils.standardize(metadataToCheck[0], metadataToCheck[1], metadataToCheck[2], "."))) {
                            // If field is allowed by type bind, add value to existing field set, otherwise remove
                            // all values for this field
                            if (allowedFieldNames.contains(fieldName)) {
                                data.getMetadata()
                                        .get(Utils.standardize(md.getMetadataField().getMetadataSchema().getName(),
                                                md.getMetadataField().getElement(),
                                                md.getMetadataField().getQualifier(),
                                                "."))
                                        .add(dto);
                            } else {
                                data.getMetadata().remove(Utils.standardize(metadataToCheck[0], metadataToCheck[1],
                                        metadataToCheck[2], "."));
                            }
                        } else {
                            // Add values only if allowed by type bind
                            if (allowedFieldNames.contains(fieldName)) {
                                List<MetadataValueRest> listDto = new ArrayList<>();
                                listDto.add(dto);
                                data.getMetadata()
                                        .put(Utils.standardize(md.getMetadataField().getMetadataSchema().getName(),
                                                md.getMetadataField().getElement(),
                                                md.getMetadataField().getQualifier(),
                                                "."), listDto);
                            }
                        }
                    }
                }
            }
        }
    }

    @Override
    public void doPatchProcessing(Context context, HttpServletRequest currentRequest, InProgressSubmission source,
            Operation op, SubmissionStepConfig stepConf) throws Exception {

        String[] pathParts = op.getPath().substring(1).split("/");
        DCInputSet inputConfig = inputReader.getInputsByFormName(stepConf.getId());
        if ("remove".equals(op.getOp()) && pathParts.length < 3) {
            // manage delete all step fields
            String[] path = op.getPath().substring(1).split("/", 3);
            String configId = path[1];
            List<String> fieldsName = getInputFieldsName(context, inputConfig, configId);
            for (String fieldName : fieldsName) {
                String fieldPath = op.getPath() + "/" + fieldName;
                Operation fieldRemoveOp = new RemoveOperation(fieldPath);
                this.performWithMappedMetadata(context, currentRequest, source, fieldRemoveOp, fieldName, inputConfig);
            }
        } else {
            PatchOperation<MetadataValueRest> patchOperation = new PatchOperationFactory()
                        .instanceOf(DESCRIBE_STEP_METADATA_OPERATION_ENTRY, op.getOp());
            String[] split = patchOperation.getAbsolutePath(op.getPath()).split("/");
            if (inputConfig.isFieldPresent(split[0])) {
                checkWriteAllowed(context, inputConfig, split[0]);
                if (op instanceof MoveOperation) {
                    // A move changes the order of the values of the field in "from"
                    String from = ((MoveOperation) op).getFrom();
                    checkWriteAllowed(context, inputConfig, patchOperation.getAbsolutePath(from).split("/")[0]);
                }
                this.performWithMappedMetadata(context, currentRequest, source, op, split[0], inputConfig);
            } else {
                throw new UnprocessableEntityException("The field " + split[0] + " is not present in section "
                                                                                   + inputConfig.getFormName());
            }
        }
    }

    private void checkWriteAllowed(Context context, DCInputSet inputConfig, String fieldName)
            throws AuthorizeException {
        if (!inputConfig.isFieldWriteAllowed(context, fieldName)) {
            throw new AuthorizeException("The form does not allow the current user to change " + fieldName);
        }
    }

    private List<String> getInputFieldsName(Context context, DCInputSet inputConfig, String configId)
            throws DCInputsReaderException {
        List<String> fieldsName = new ArrayList<String>();
        for (DCInput[] row : inputConfig.getFields()) {
            for (DCInput input : row) {
                // A field the user may not change stays, as if it was not in the form
                if (!input.isAllowedAction(context, ACL.ACTION_WRITE)) {
                    continue;
                }
                if (input.isQualdropValue()) {
                    for (Object qualifier : input.getPairs()) {
                        fieldsName.add(input.getFieldName() + "." + (String) qualifier);
                    }
                } else if (StringUtils.equalsIgnoreCase(input.getInputType(), "group") ||
                        StringUtils.equalsIgnoreCase(input.getInputType(), "inline-group")) {
                    log.info("Called child form:" + configId + "-" +
                        Utils.standardize(input.getSchema(), input.getElement(), input.getQualifier(), "-"));
                    DCInputSet inputConfigChild = inputReader.getInputsByFormName(configId + "-" + Utils
                        .standardize(input.getSchema(), input.getElement(), input.getQualifier(), "-"));
                    fieldsName.addAll(getInputFieldsName(context, inputConfigChild, configId));
                } else {
                    fieldsName.add(input.getFieldName());
                }
            }
        }
        return fieldsName;
    }

    /**
     * Perform the operation. If the input field has the `mapped-to-if-not-default` definition, keep the metadata
     * defined there in line with the values of the input field.
     */
    private void performWithMappedMetadata(Context context, HttpServletRequest currentRequest,
                                           InProgressSubmission source, Operation op, String inputField,
                                           DCInputSet inputConfig) throws Exception {
        PatchOperation<MetadataValueRest> patchOperation = new PatchOperationFactory()
                .instanceOf(DESCRIBE_STEP_METADATA_OPERATION_ENTRY, op.getOp());
        // a relationship field has no metadata, so its name is null
        String mappedField = inputField == null ? null : this.getMappedToIfNotDefault(inputField, inputConfig);
        if (StringUtils.isBlank(mappedField)) {
            patchOperation.perform(context, currentRequest, source, op);
            return;
        }

        List<String> oldValues = this.getMappedValues(source.getItem(), inputField);
        patchOperation.perform(context, currentRequest, source, op);
        List<String> newValues = this.getMappedValues(source.getItem(), inputField);
        this.updateMappedMetadata(context, source.getItem(), mappedField, oldValues, newValues);
    }

    /**
     * Get the values which the given input field stores to its `mapped-to-if-not-default` metadata.
     * @param item the item in the submission
     * @param inputField the input field, e.g. `local.sponsor`
     * @return for the `local.sponsor` the EU identifiers of the EU sponsors, for other fields all their values
     */
    private List<String> getMappedValues(Item item, String inputField) {
        List<String> mappedValues = new ArrayList<>();
        for (MetadataValue metadataValue : itemService.getMetadataByMetadataString(item, inputField)) {
            String value = metadataValue.getValue();
            if (value != null && StringUtils.equals("local.sponsor", inputField)) {
                value = this.getEuIdentifier(value);
            }
            if (StringUtils.isNotBlank(value)) {
                mappedValues.add(value);
            }
        }
        return mappedValues;
    }

    /**
     * Get the `info:eu-repo...` identifier from the value of the `local.sponsor`.
     * @return NULL - the sponsor is not an EU sponsor
     */
    private String getEuIdentifier(String sponsor) {
        // the eu info is on the 4th index of the complexInputType
        String[] sponsorParts = sponsor.split(";");
        if (sponsorParts.length <= 4) {
            return null;
        }
        // the identifier is stored without the country, which is the 6th part of the full identifier
        String[] euIdentifierParts = sponsorParts[4].split("/");
        int length = euIdentifierParts.length == 6 ? 5 : euIdentifierParts.length;
        return String.join("/", Arrays.copyOf(euIdentifierParts, length)).trim();
    }

    /**
     * Apply the change of the input field to the mapped metadata. The values are compared, not their positions, because
     * not every value of the input field has a mapped value and the metadata can have values from other sources.
     */
    private void updateMappedMetadata(Context context, Item item, String mappedField, List<String> oldValues,
                                      List<String> newValues) throws SQLException {
        // two sponsors can have the same project, so every value removes only one occurrence
        List<String> valuesToRemove = new ArrayList<>(oldValues);
        newValues.forEach(valuesToRemove::remove);
        List<String> valuesToAdd = new ArrayList<>(newValues);
        List<MetadataValue> metadataToRemove = new ArrayList<>();
        for (MetadataValue metadataValue : itemService.getMetadataByMetadataString(item, mappedField)) {
            if (valuesToRemove.remove(metadataValue.getValue())) {
                metadataToRemove.add(metadataValue);
            } else {
                valuesToAdd.remove(metadataValue.getValue());
            }
        }

        if (!metadataToRemove.isEmpty()) {
            itemService.removeMetadataValues(context, item, metadataToRemove);
        }
        String[] field = Utils.tokenize(mappedField);
        for (String value : valuesToAdd) {
            // the explicit authority skips the authority lookup, there is no authority for the mapped value
            itemService.addMetadata(context, item, field[0], field[1], field[2], null, value, null, Choices.CF_UNSET);
        }
    }

    /**
     * Load the `mapped-to-if-not-default` from the complex input field definition
     * @param complexDefinition
     * @return NULL - the `mapped-to-if-not-default` is not defined OR value - the mapped-to-if-not-default is defined
     */
    private String loadMappedToIfNotDefaultFromComplex(DCInput.ComplexDefinition complexDefinition) {
        Map<String, Map<String, String>> inputs = complexDefinition.getInputs();
        for (String inputName : inputs.keySet()) {
            Map<String, String> inputDefinition = inputs.get(inputName);
            for (String inputDefinitionValue : inputDefinition.keySet()) {
                if (StringUtils.equals(inputDefinitionValue, "mapped-to-if-not-default")) {
                    return inputDefinition.get(inputDefinitionValue);
                }
            }
        }
        return null;
    }

    /**
     * From the input configuration load the `mapped-to-if-not-default` definition in the complex input field
     * definitions
     * @param inputFieldMetadata the metadata where should be stored data from the FE request
     * @param inputConfig current input fields configuratino
     * @return NULL - the `mapped-to-if-not-default` is not defined OR value - the mapped-to-if-not-default is defined
     */
    private String getMappedToIfNotDefault(String inputFieldMetadata, DCInputSet inputConfig) {
        List<DCInput[]> inputsListOfList = Arrays.asList(inputConfig.getFields());
        for (DCInput[] inputsList : inputsListOfList) {
            List<DCInput> inputs = Arrays.asList(inputsList);
            for (DCInput input : inputs) {
                if (!StringUtils.equals("complex", input.getInputType())) {
                    break;
                }

                String[] metadataFieldName = inputFieldMetadata.split("\\.");
                if (!StringUtils.equals(metadataFieldName[0], input.getSchema()) ||
                        !StringUtils.equals(metadataFieldName[1], input.getElement()) ||
                        (metadataFieldName.length > 2 &&
                                !StringUtils.equals(metadataFieldName[2], input.getQualifier()))) {
                    break;
                }

                String mappedToIfNotDefault = this.loadMappedToIfNotDefaultFromComplex(input.getComplexDefinition());
                if (StringUtils.isNotBlank(mappedToIfNotDefault)) {
                    return mappedToIfNotDefault;
                }
            }
        }
        return null;
    }
}
