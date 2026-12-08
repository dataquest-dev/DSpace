/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.content.security;

import java.io.InputStream;

import org.apache.commons.codec.CharEncoding;
import org.apache.commons.io.IOUtils;
import org.apache.solr.client.solrj.SolrQuery;
import org.apache.solr.common.SolrDocumentList;
import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.mediafilter.factory.MediaFilterServiceFactory;
import org.dspace.app.mediafilter.service.MediaFilterService;
import org.dspace.authorize.factory.AuthorizeServiceFactory;
import org.dspace.authorize.service.AuthorizeService;
import org.dspace.builder.BitstreamBuilder;
import org.dspace.builder.BundleBuilder;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.builder.ResourcePolicyBuilder;
import org.dspace.builder.WorkspaceItemBuilder;
import org.dspace.content.Bitstream;
import org.dspace.content.Bundle;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.content.Item;
import org.dspace.content.WorkspaceItem;
import org.dspace.content.factory.ContentServiceFactory;
import org.dspace.content.service.BundleService;
import org.dspace.content.service.InstallItemService;
import org.dspace.content.service.ItemService;
import org.dspace.core.Constants;
import org.dspace.discovery.MockSolrSearchCore;
import org.dspace.eperson.Group;
import org.dspace.eperson.factory.EPersonServiceFactory;
import org.dspace.eperson.service.GroupService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

/**
 * Tests of the requirement that some bundles and bitstreams should not inherit parent container
 * policies (e.g. TEXT, LICENSE, SWORD)
 *
 * @author Kim Shepherd
 */
public class RestrictedBundleBitstreamIT extends AbstractIntegrationTestWithDatabase {

    private final BundleService bundleService = ContentServiceFactory.getInstance().getBundleService();
    private final MediaFilterService mediaFilterService =
            MediaFilterServiceFactory.getInstance().getMediaFilterService();
    private final InstallItemService installItemService = ContentServiceFactory.getInstance().getInstallItemService();
    private final ItemService itemService = ContentServiceFactory.getInstance().getItemService();
    private final AuthorizeService authorizeService = AuthorizeServiceFactory.getInstance().getAuthorizeService();
    private final GroupService groupService = EPersonServiceFactory.getInstance().getGroupService();

    Collection collection;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        context.turnOffAuthorisationSystem();
        Community parentCommunity = CommunityBuilder.createCommunity(context)
                .withName("parent community")
                .build();
        collection = CollectionBuilder.createCollection(context, parentCommunity)
                .withName("Test Restricted Bundle Collection").build();
        context.restoreAuthSystemState();
    }
    @Test
    public void testRestrictedBundleBitstreamInProgress() throws Exception {
        context.turnOffAuthorisationSystem();
        WorkspaceItem workspaceItem = WorkspaceItemBuilder.createWorkspaceItem(context, collection)
                .withSubmitter(eperson)
                .withTitle("In-progress item with a license added")
                .build();
        context.restoreAuthSystemState();

        Bundle licenseBundle = BundleBuilder.createBundle(context, workspaceItem.getItem())
            .withName("LICENSE").build();
        Bitstream licenseBitstream = BitstreamBuilder.createBitstream(context, licenseBundle,
                IOUtils.toInputStream("TEST LICENCE", CharEncoding.UTF_8)).build();

        // Install the item
        context.turnOffAuthorisationSystem();
        installItemService.installItem(context, workspaceItem);
        context.restoreAuthSystemState();

        Bundle reloadedLicenseBundle = context.reloadEntity(licenseBundle);
        Bitstream reloadedBitstream = context.reloadEntity(licenseBitstream);

        // Expect license bundle and bitstream to have NO policies
        Assert.assertTrue("Installed license bundle should have NO policies",
                authorizeService.getPolicies(context, reloadedLicenseBundle).isEmpty());
        Assert.assertTrue("Installed license bitstream should have NO policies",
                authorizeService.getPolicies(context, reloadedBitstream).isEmpty());

    }

    @Test
    public void testRestrictedBundleBitstreamArchived() throws Exception {
        context.turnOffAuthorisationSystem();
        // New public item, in archive. Then add a SWORD bundle + bitstream.
        Item item = ItemBuilder.createItem(context, collection)
                .withTitle("Archived item with SWORD bundle added")
                .inArchive()
                .build();
        Bundle swordBundle = BundleBuilder.createBundle(context, item).withName("SWORD").build();
        InputStream bitstreamContent = IOUtils.toInputStream("Test archived bitstream", CharEncoding.UTF_8);
        Bitstream bitstream = BitstreamBuilder.createBitstream(context, item, bitstreamContent)
                .withName("SWORD file").build();
        bundleService.addBitstream(context, swordBundle, bitstream);
        context.restoreAuthSystemState();

        // Expect NO policies on bundle or bitstream
        Bundle reloadedSwordBundle = context.reloadEntity(swordBundle);
        Bitstream reloadedSwordBitstream = context.reloadEntity(bitstream);
        Assert.assertTrue("SWORD bundle should contain no resource policies",
                authorizeService.getPolicies(context, reloadedSwordBundle).isEmpty());
        Assert.assertTrue("SWORD bitstream should contain no resource policies",
                authorizeService.getPolicies(context, reloadedSwordBitstream).isEmpty());
    }

    @Test
    public void testRestrictedBundleBitstreamMediaFilter() throws Exception {
        context.turnOffAuthorisationSystem();
        // New public item, in archive. Then add a TEXT bundle + bitstream and call the
        // "update policies" method with the media filter service, which normally applies additional policies.
        Item item = ItemBuilder.createItem(context, collection)
                .withTitle("Archived item with SWORD bundle added")
                .inArchive()
                .build();
        Bundle textBundle = BundleBuilder.createBundle(context, item).withName("TEXT").build();
        InputStream bitstreamContent = IOUtils.toInputStream("Test archived bitstream", CharEncoding.UTF_8);
        Bitstream bitstream = BitstreamBuilder.createBitstream(context, item, bitstreamContent)
                .withName("Derived fulltext file").build();
        bundleService.addBitstream(context, textBundle, bitstream);
        mediaFilterService.updatePoliciesOfDerivativeBitstreams(context, item, bitstream);
        context.restoreAuthSystemState();

        // Expect NO policies on bundle or bitstream
        Bundle reloadedSwordBundle = context.reloadEntity(textBundle);
        Bitstream reloadedSwordBitstream = context.reloadEntity(bitstream);
        Assert.assertTrue("TEXT bundle should contain no resource policies",
                authorizeService.getPolicies(context, reloadedSwordBundle).isEmpty());
        Assert.assertTrue("TEXT bitstream should contain no resource policies",
                authorizeService.getPolicies(context, reloadedSwordBitstream).isEmpty());
    }

    @Test
    public void testRestrictedBundleBitstreamAddedWhileWithdrawn() throws Exception {
        context.turnOffAuthorisationSystem();
        // A withdrawn item is not archived, but a restricted bundle added to it must still get no policies,
        // otherwise it is public once the item is reinstated.
        Item item = ItemBuilder.createItem(context, collection)
                .withTitle("Withdrawn item with a license added")
                .withdrawn()
                .build();
        Bundle originalBundle = BundleBuilder.createBundle(context, item).withName("ORIGINAL").build();
        Bundle licenseBundle = BundleBuilder.createBundle(context, item).withName("LICENSE").build();
        Bitstream licenseBitstream = BitstreamBuilder.createBitstream(context, licenseBundle,
                IOUtils.toInputStream("TEST LICENCE", CharEncoding.UTF_8)).build();

        itemService.reinstate(context, context.reloadEntity(item));
        context.restoreAuthSystemState();

        // Query the policies from the database: the in-memory policy list of a DSpaceObject is not updated
        // when policies are added or removed.
        Assert.assertFalse("Reinstated item's ORIGINAL bundle should be readable again",
                authorizeService.getPoliciesActionFilter(context, originalBundle, Constants.READ).isEmpty());
        Assert.assertTrue("Reinstated item's license bundle should have NO policies",
                authorizeService.getPolicies(context, licenseBundle).isEmpty());
        Assert.assertTrue("Reinstated item's license bitstream should have NO policies",
                authorizeService.getPolicies(context, licenseBitstream).isEmpty());
    }

    @Test
    public void testRestrictedBundleWithdrawnBeforeRestrictionStaysAdminOnlyOnReinstate() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection)
                .withTitle("Item withdrawn while its license was still public")
                .inArchive()
                .build();
        Bundle licenseBundle = BundleBuilder.createBundle(context, item).withName("LICENSE").build();
        Bitstream licenseBitstream = BitstreamBuilder.createBitstream(context, licenseBundle,
                IOUtils.toInputStream("TEST LICENCE", CharEncoding.UTF_8)).build();
        // The anonymous READ policies a LICENSE bundle got before the bundle was restricted
        Group anonymous = groupService.findByName(context, Group.ANONYMOUS);
        authorizeService.addPolicy(context, licenseBundle, Constants.READ, anonymous);
        authorizeService.addPolicy(context, licenseBitstream, Constants.READ, anonymous);

        itemService.withdraw(context, item);
        itemService.reinstate(context, item);
        context.restoreAuthSystemState();

        Assert.assertTrue("Reinstated item's license bundle should have NO policies",
                authorizeService.getPolicies(context, licenseBundle).isEmpty());
        Assert.assertTrue("Reinstated item's license bitstream should have NO policies",
                authorizeService.getPolicies(context, licenseBitstream).isEmpty());
    }

    @Test
    public void testRestrictedTextIsIndexedWhenNonAdminReindexes() throws Exception {
        context.turnOffAuthorisationSystem();
        Item item = ItemBuilder.createItem(context, collection)
                .withTitle("Archived item with extracted text")
                .inArchive()
                .build();
        BitstreamBuilder.createBitstream(context, item, IOUtils.toInputStream("source", CharEncoding.UTF_8))
                .withName("source.pdf").build();
        Bundle textBundle = BundleBuilder.createBundle(context, item).withName("TEXT").build();
        BitstreamBuilder.createBitstream(context, textBundle,
                IOUtils.toInputStream("restrictedfulltextword", CharEncoding.UTF_8))
                .withName("source.pdf.txt").build();
        // A user with WRITE on the item (e.g. allowed to edit metadata) is not allowed to read the admin-only TEXT
        ResourcePolicyBuilder.createResourcePolicy(context, eperson, null)
                .withDspaceObject(item).withAction(Constants.WRITE).build();
        context.restoreAuthSystemState();

        // The edit is reindexed with the editor's context, so the authorization system is on.
        context.setCurrentUser(eperson);
        item = context.reloadEntity(item);
        itemService.addMetadata(context, item, "dc", "description", null, null, "edited by a non-admin");
        itemService.update(context, item);
        context.commit();

        MockSolrSearchCore solrSearchCore = DSpaceServicesFactory.getInstance().getServiceManager()
                .getServiceByName(null, MockSolrSearchCore.class);
        SolrDocumentList documents = solrSearchCore.getSolr()
                .query(new SolrQuery("search.resourceid:" + item.getID())).getResults();
        Assert.assertEquals(1, documents.size());
        String fullText = String.valueOf(documents.get(0).getFieldValues("fulltext"));
        Assert.assertTrue("The extracted text should be indexed, but was: " + fullText,
                fullText.contains("restrictedfulltextword"));
    }
}
