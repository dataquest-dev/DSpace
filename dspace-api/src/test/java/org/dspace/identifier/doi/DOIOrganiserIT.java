/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.identifier.doi;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.dspace.AbstractIntegrationTestWithDatabase;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.builder.ItemBuilder;
import org.dspace.content.Collection;
import org.dspace.identifier.DOI;
import org.dspace.identifier.DOIIdentifierProvider;
import org.dspace.identifier.factory.IdentifierServiceFactory;
import org.dspace.identifier.service.DOIService;
import org.junit.After;
import org.junit.Test;

/**
 * Runs doi-organiser with a registration agency that rejects one DOI.
 */
public class DOIOrganiserIT extends AbstractIntegrationTestWithDatabase {

    private static final String REJECTED = "10.5072/rejected";
    private static final String ACCEPTED = "10.5072/accepted";

    private final DOIService doiService = IdentifierServiceFactory.getInstance().getDOIService();

    @After
    public void deleteDois() throws Exception {
        for (String doi : List.of(REJECTED, ACCEPTED)) {
            doiService.delete(context, doiService.findByDoi(context, doi));
        }
        context.commit();
    }

    @Test
    public void rejectedDoiIsTriedOnceInOneRun() throws Exception {
        context.turnOffAuthorisationSystem();
        Collection collection = CollectionBuilder
            .createCollection(context, CommunityBuilder.createCommunity(context).build()).build();
        queueForRegistration(REJECTED, collection);
        queueForRegistration(ACCEPTED, collection);
        context.commit();

        List<String> tried = new ArrayList<>();
        DOIIdentifierProvider provider = mock(DOIIdentifierProvider.class);
        doAnswer(call -> {
            String doi = call.getArgument(2, String.class).substring(DOI.SCHEME.length());
            tried.add(doi);
            if (tried.size() > 6) {
                // an Error, the organiser goes on after an Exception
                throw new AssertionError("doi-organiser does not end, it tried " + tried);
            }
            if (doi.equals(REJECTED)) {
                throw new DOIIdentifierException("rejected", DOIIdentifierException.BAD_REQUEST);
            }
            doiService.findByDoi(context, doi).setStatus(DOIIdentifierProvider.IS_REGISTERED);
            return null;
        }).when(provider).registerOnline(any(), any(), anyString(), any());

        DOIOrganiser.runCLI(context, new DOIOrganiser(context, provider), new String[] {"-r"});

        // a new item gets its own DOI too, these are not checked
        tried.retainAll(List.of(REJECTED, ACCEPTED));
        assertEquals(List.of(REJECTED, ACCEPTED), tried);
        assertEquals("the rejected DOI waits for the next run", DOIIdentifierProvider.TO_BE_REGISTERED,
                     doiService.findByDoi(context, REJECTED).getStatus());
        assertEquals(DOIIdentifierProvider.IS_REGISTERED, doiService.findByDoi(context, ACCEPTED).getStatus());
    }

    private void queueForRegistration(String name, Collection collection) throws Exception {
        DOI doi = doiService.create(context);
        doi.setDoi(name);
        doi.setDSpaceObject(ItemBuilder.createItem(context, collection).withTitle(name).build());
        doi.setStatus(DOIIdentifierProvider.TO_BE_REGISTERED);
        doiService.update(context, doi);
    }
}
