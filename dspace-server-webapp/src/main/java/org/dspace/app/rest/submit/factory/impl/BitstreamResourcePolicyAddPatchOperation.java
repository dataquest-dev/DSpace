/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.submit.factory.impl;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.collections.CollectionUtils;
import org.dspace.app.rest.model.AccessConditionDTO;
import org.dspace.app.rest.model.patch.LateObjectEvaluator;
import org.dspace.authorize.ResourcePolicy;
import org.dspace.authorize.service.ResourcePolicyService;
import org.dspace.content.Bitstream;
import org.dspace.content.InProgressSubmission;
import org.dspace.content.Item;
import org.dspace.core.Context;
import org.dspace.core.ProvenanceService;
import org.dspace.submit.model.UploadConfiguration;
import org.dspace.submit.model.UploadConfigurationService;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Submission "add" operation to add resource policies in the Bitstream
 *
 * @author Luigi Andrea Pascarelli (luigiandrea.pascarelli at 4science.it)
 */
public class BitstreamResourcePolicyAddPatchOperation extends AddPatchOperation<AccessConditionDTO> {

    @Autowired
    ProvenanceService provenanceService;

    @Autowired
    private ResourcePolicyService resourcePolicyService;

    @Autowired
    UploadConfigurationService uploadConfigurationService;

    @Override
    void add(Context context, HttpServletRequest currentRequest, InProgressSubmission source, String path, Object value)
            throws Exception {
        //"absolutePath": "files/0/accessConditions"
        //"path": "/sections/upload/files/0/accessConditions"
        String[] splitAbsPath = getAbsolutePath(path).split("/");
        String[] splitPath = path.split("/");
        Item item = source.getItem();

        Bitstream bitstream = UploadedFileUtils.findByIndex(source.getItem(), splitAbsPath[1]);

        UploadConfiguration uploadConfig = uploadConfigurationService.getMap().get(splitPath[2]);
        List<AccessConditionDTO> newAccessConditions = new ArrayList<AccessConditionDTO>();
        if (splitAbsPath.length == 3) {
            resourcePolicyService.removePolicies(context, bitstream, ResourcePolicy.TYPE_CUSTOM);
            newAccessConditions = evaluateArrayObject((LateObjectEvaluator) value);
        } else if (splitAbsPath.length == 4) {
            // contains "-", call index-based accessConditions it make not sense
            newAccessConditions.add(evaluateSingleObject((LateObjectEvaluator) value));
        }

        if (CollectionUtils.isNotEmpty(newAccessConditions)) {
            BitstreamResourcePolicyUtils.findApplyResourcePolicy(context, uploadConfig, bitstream,
                                                                 newAccessConditions);
            String name;
            for (AccessConditionDTO newAccessCondition : newAccessConditions) {
                name = newAccessCondition.getName();
                provenanceService.setBitstreamPolicies(context, bitstream, item, name);
            }
        }
    }

    @Override
    protected Class<AccessConditionDTO[]> getArrayClassForEvaluation() {
        return AccessConditionDTO[].class;
    }

    @Override
    protected Class<AccessConditionDTO> getClassForEvaluation() {
        return AccessConditionDTO.class;
    }
}
