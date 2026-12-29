/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import static org.junit.Assert.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configurator;
import org.apache.logging.log4j.core.config.Property;
import org.dspace.app.rest.test.AbstractControllerIntegrationTest;
import org.dspace.builder.CollectionBuilder;
import org.dspace.builder.CommunityBuilder;
import org.dspace.content.Collection;
import org.junit.Test;

/**
 * The check of the permission to read a logo does not fill the log with warnings of Hibernate.
 */
public class LogoPermissionLogIT extends AbstractControllerIntegrationTest {

    @Test
    public void collectionWithLogoLogsNoFailedLoad() throws Exception {
        context.turnOffAuthorisationSystem();
        parentCommunity = CommunityBuilder.createCommunity(context).withLogo("community logo").build();
        Collection collection = CollectionBuilder.createCollection(context, parentCommunity)
                                                 .withLogo("collection logo").build();
        context.restoreAuthSystemState();
        context.commit();
        // the request has to load the logo from the database, as it does in a running server
        context.uncacheEntities();

        List<String> failedLoads = new CopyOnWriteArrayList<>();
        AbstractAppender appender = new AbstractAppender("failed-loads", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getMessage().getFormattedMessage().contains("HHH000327")) {
                    failedLoads.add(event.getMessage().getFormattedMessage());
                }
            }
        };
        Logger logger = (Logger) LogManager.getLogger("org.hibernate");
        Level level = logger.getLevel();
        appender.start();
        logger.addAppender(appender);
        Configurator.setLevel("org.hibernate", Level.INFO);
        try {
            getClient().perform(get("/api/core/collections/" + collection.getID()).param("embed", "logo"))
                       .andExpect(status().isOk());
        } finally {
            Configurator.setLevel("org.hibernate", level);
            logger.removeAppender(appender);
            appender.stop();
        }

        assertEquals(List.of(), failedLoads);
    }
}
