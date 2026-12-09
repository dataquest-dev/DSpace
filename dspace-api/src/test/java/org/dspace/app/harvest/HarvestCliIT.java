/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.harvest;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.app.launcher.ScriptLauncher;
import org.dspace.app.scripts.handler.impl.TestDSpaceRunnableHandler;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.content.Collection;
import org.dspace.content.Community;
import org.dspace.harvest.HarvestedCollection;
import org.dspace.harvest.factory.HarvestServiceFactory;
import org.dspace.harvest.service.HarvestedCollectionService;
import org.junit.Test;

/**
 * Integration tests for the {@code harvest} command line script.
 */
public class HarvestCliIT extends AbstractIntegrationTestWithDatabase {

    private static final String PAUSED_MESSAGE = "Automatic harvesting of this collection is paused";

    private final HarvestedCollectionService harvestedCollectionService =
        HarvestServiceFactory.getInstance().getHarvestedCollectionService();

    @Test
    public void runStartedByHandResumesAPausedCollectionAndKeepsLastHarvested() throws Exception {
        Instant lastHarvested = Instant.now().minus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

        context.turnOffAuthorisationSystem();
        Community community = CommunityBuilder.createCommunity(context).build();
        Collection collection = CollectionBuilder.createCollection(context, community).build();
        HarvestedCollection paused = harvestedCollectionService.create(context, collection);
        // nothing listens on port 1, so the harvest itself fails fast once it has been allowed to start
        paused.setHarvestParams(HarvestedCollection.TYPE_FULL, "http://127.0.0.1:1/oai/request", "all", "dc");
        paused.setHarvestStatus(HarvestedCollection.STATUS_UNKNOWN_ERROR);
        paused.setHarvestMessage(PAUSED_MESSAGE);
        paused.setLastHarvested(lastHarvested);
        harvestedCollectionService.update(context, paused);
        context.restoreAuthSystemState();
        context.commit();

        TestDSpaceRunnableHandler handler = new TestDSpaceRunnableHandler();
        String[] args = new String[] {"harvest", "-r", "-e", admin.getEmail(), "-c", collection.getID().toString()};
        ScriptLauncher.handleScript(args, ScriptLauncher.getConfig(kernelImpl), handler, kernelImpl);

        assertThat(handler.getErrorMessages(), not(hasItem("Initializing the harvester failed.")));
        assertThat(handler.getInfoMessages(), hasItem("Initialized the harvester successfully"));

        context.uncacheEntity(paused);
        HarvestedCollection afterRun = harvestedCollectionService.find(context, context.reloadEntity(collection));
        assertThat(afterRun.getHarvestMessage(), not(PAUSED_MESSAGE));
        assertEquals(lastHarvested, afterRun.getHarvestDate());
    }
}
