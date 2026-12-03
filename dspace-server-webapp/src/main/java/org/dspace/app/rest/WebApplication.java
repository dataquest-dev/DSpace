/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest;

import java.io.IOException;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.Filter;
import org.apache.catalina.filters.RemoteIpFilter;
import org.dspace.app.ldn.LDNQueueExtractor;
import org.dspace.app.ldn.LDNQueueTimeoutChecker;
import org.dspace.app.rest.filter.DSpaceRequestContextFilter;
import org.dspace.app.rest.model.hateoas.DSpaceLinkRelationProvider;
import org.dspace.app.rest.parameter.resolver.SearchFilterResolver;
import org.dspace.app.rest.utils.ApplicationConfig;
import org.dspace.app.rest.utils.DSpaceAPIRequestLoggingFilter;
import org.dspace.app.sitemap.GenerateSitemaps;
import org.dspace.app.solrdatabaseresync.SolrDatabaseResyncCli;
import org.dspace.app.util.DSpaceContextListener;
import org.dspace.core.Utils;
import org.dspace.google.GoogleAsyncEventListener;
import org.dspace.services.ConfigurationService;
import org.dspace.services.factory.DSpaceServicesFactory;
import org.dspace.utils.servlet.DSpaceWebappServletFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.hateoas.server.LinkRelationProvider;
import org.springframework.lang.NonNull;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.context.request.RequestContextListener;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Main configuration for the dspace web module.
 *
 * @author Andrea Bollini (andrea.bollini at 4science.it)
 * @author Tim Donohue
 * @author Luca Giamminonni (luca.giamminonni at 4science.it)
 */
@EnableScheduling
@EnableCaching
@Configuration
public class WebApplication {

    private static final String[] CORS_ALLOWED_HEADERS = {
        "Accept", "Authorization", "Content-Type", "Origin", "X-On-Behalf-Of",
        "X-Requested-With", "X-XSRF-TOKEN", "X-CORRELATION-ID", "X-REFERRER",
        "x-captcha-payload"
    };

    private static final String[] CORS_EXPOSED_HEADERS = {
        "Authorization", "DSPACE-XSRF-TOKEN", "Location", "WWW-Authenticate"
    };

    @Autowired
    private ApplicationConfig configuration;

    @Autowired
    private GoogleAsyncEventListener googleAsyncEventListener;

    @Scheduled(cron = "${sitemap.cron:-}")
    public void generateSitemap() throws IOException, SQLException {
        GenerateSitemaps.generateSitemapsScheduled();
    }

    @Scheduled(cron = "${ldn.queue.extractor.cron:-}")
    public void ldnExtractFromQueue() throws IOException, SQLException {
        if (!configuration.getLdnEnabled()) {
            return;
        }
        LDNQueueExtractor.extractMessageFromQueue();
    }

    @Scheduled(cron = "${ldn.queue.timeout.checker.cron:-}")
    public void ldnQueueTimeoutCheck() throws IOException, SQLException {
        if (!configuration.getLdnEnabled()) {
            return;
        }
        LDNQueueTimeoutChecker.checkQueueMessageTimeout();
    }

    @Scheduled(cron = "${solr-database-resync.cron:-}")
    public void solrDatabaseResync() throws Exception {
        SolrDatabaseResyncCli.runScheduled();
    }

    @Scheduled(cron = "${google.analytics.cron:-}")
    public void sendGoogleAnalyticsEvents() {
        googleAsyncEventListener.sendCollectedEvents();
    }

    /**
     * Register the "DSpaceContextListener" so that it is loaded
     * for this Application.
     *
     * @return DSpaceContextListener
     */
    @Bean
    @Order(2)
    protected DSpaceContextListener dspaceContextListener() {
        // This listener initializes the DSpace Context object
        return new DSpaceContextListener();
    }

    /**
     * Register the DSpaceWebappServletFilter, which initializes the
     * DSpace RequestService / SessionService
     *
     * @return DSpaceWebappServletFilter
     */
    @Bean
    @Order(1)
    protected Filter dspaceWebappServletFilter() {
        return new DSpaceWebappServletFilter();
    }

    /**
     * Register the DSpaceRequestContextFilter, a Filter which checks for open
     * Context objects *after* a request has been fully processed, and closes them
     *
     * @return DSpaceRequestContextFilter
     */
    @Bean
    @Order(2)
    protected Filter dspaceRequestContextFilter() {
        return new DSpaceRequestContextFilter();
    }

    /**
     * Register the DSpaceAPIRequestLoggingFilter, a Filter that provides Mapped
     * Diagnostic Context for the DSpace Server Webapp
     *
     * @return DSpaceRequestContextFilter
     */
    @Bean
    @Order(3)
    protected Filter dspaceApiLoggingRequest() {
        return new DSpaceAPIRequestLoggingFilter();
    }

    /**
     * Reverse-proxy addresses always trusted by {@link #remoteIpFilter()}: the IPv4 and IPv6 loopback.
     * The rest of the trusted set is derived from the existing "proxies.trusted.*" configuration, so the
     * filter and {@link org.dspace.service.ClientInfoService} share a single trusted-proxy source.
     */
    private static final String LOOPBACK_PROXIES =
        "127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|0:0:0:0:0:0:0:1|::1";

    /**
     * Resolve the originating client address, scheme and host from the reverse proxy's X-Forwarded-*
     * headers, but only when the request arrives from a trusted proxy. The trusted proxies come from the
     * same configuration DSpace already uses for forwarded headers (loopback, "proxies.trusted.ipranges",
     * and the UI/SSR address when "proxies.trusted.include_ui_ip" is set), so this filter and
     * {@link org.dspace.service.ClientInfoService} agree on which proxies to trust. Registered with the
     * highest precedence (see {@link #remoteIpFilterRegistration()}), so the resolved values are available
     * to every downstream filter and controller (request.getRemoteAddr(), link generation, authentication,
     * statistics). Used together with server.forward-headers-strategy=NONE.
     *
     * @return the configured RemoteIpFilter
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    protected Filter remoteIpFilter() {
        ConfigurationService configurationService = DSpaceServicesFactory.getInstance().getConfigurationService();
        RemoteIpFilter remoteIpFilter = new RemoteIpFilter();
        remoteIpFilter.setInternalProxies(trustedProxiesRegex(configurationService));
        remoteIpFilter.setRemoteIpHeader("x-forwarded-for");
        remoteIpFilter.setProtocolHeader("x-forwarded-proto");
        remoteIpFilter.setPortHeader("x-forwarded-port");
        remoteIpFilter.setHostHeader("x-forwarded-host");
        return remoteIpFilter;
    }

    /**
     * Build the RemoteIpFilter "internalProxies" regex from the existing trusted-proxy configuration, so it
     * matches {@link org.dspace.service.ClientInfoService}: loopback, every "proxies.trusted.ipranges"
     * entry, and (when "proxies.trusted.include_ui_ip" is true, the default) the IP address(es) of
     * "dspace.ui.url".
     */
    private String trustedProxiesRegex(ConfigurationService configurationService) {
        List<String> patterns = new ArrayList<>();
        patterns.add(LOOPBACK_PROXIES);
        String[] ranges = configurationService.getArrayProperty("proxies.trusted.ipranges");
        if (ranges != null) {
            for (String range : ranges) {
                String pattern = ipRangeToRegex(range);
                if (pattern != null) {
                    patterns.add(pattern);
                }
            }
        }
        if (configurationService.getBooleanProperty("proxies.trusted.include_ui_ip", true)) {
            String[] uiIps = Utils.getIPAddresses(configurationService.getProperty("dspace.ui.url"));
            if (uiIps != null) {
                for (String uiIp : uiIps) {
                    patterns.add(uiIp.replace(".", "\\."));
                }
            }
        }
        return String.join("|", patterns);
    }

    /**
     * Convert a "proxies.trusted.ipranges" entry to a regex fragment. Supports a full IPv4 address and a
     * dotted 1-to-3 octet prefix (an implicit /8, /16 or /24, as in DSpace's IPTable). Returns null for
     * anything else (empty, CIDR, hyphenated range or IPv6), which the caller skips.
     */
    private String ipRangeToRegex(String range) {
        String value = range == null ? "" : range.trim();
        if (value.isEmpty() || value.contains("/") || value.contains("-") || value.contains(":")) {
            return null;
        }
        String[] octets = value.split("\\.");
        if (octets.length < 1 || octets.length > 4) {
            return null;
        }
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < octets.length; i++) {
            if (!octets[i].matches("\\d{1,3}")) {
                return null;
            }
            if (i > 0) {
                regex.append("\\.");
            }
            regex.append(octets[i]);
        }
        for (int i = octets.length; i < 4; i++) {
            regex.append("\\.\\d{1,3}");
        }
        return regex.toString();
    }

    /**
     * Register {@link #remoteIpFilter()} in the servlet container ahead of every other filter, including the
     * Spring Security filter chain, so that authentication, CSRF cookies and links see the resolved client
     * address, scheme and host. An explicit registration is required because Spring Boot does not apply an
     * {@code @Order} annotation on a {@code @Bean} method when it registers a plain Filter bean.
     *
     * @return the registration of the RemoteIpFilter
     */
    @Bean
    protected FilterRegistrationBean<Filter> remoteIpFilterRegistration() {
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>(remoteIpFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    public RequestContextListener requestContextListener() {
        return new RequestContextListener();
    }

    @Bean
    protected LinkRelationProvider dspaceLinkRelationProvider() {
        return new DSpaceLinkRelationProvider();
    }

    @Bean
    public WebMvcConfigurer webMvcConfigurer() {

        return new WebMvcConfigurer() {
            /**
             * Create a custom CORS mapping for the DSpace REST API (/api/ paths), based on configured allowed origins.
             * @param registry CorsRegistry
             */
            @Override
            public void addCorsMappings(@NonNull CorsRegistry registry) {
                // Get allowed origins for api and iiif endpoints.
                // The actuator endpoints are configured using management.endpoints.web.cors.* properties
                String[] corsAllowedOrigins = configuration
                        .getCorsAllowedOrigins(configuration.getCorsAllowedOriginsConfig());
                String[] iiifAllowedOrigins = configuration
                        .getCorsAllowedOrigins(configuration.getIiifAllowedOriginsConfig());
                String[] signpostingAllowedOrigins = configuration
                        .getCorsAllowedOrigins(configuration.getSignpostingAllowedOriginsConfig());

                boolean corsAllowCredentials = configuration.getCorsAllowCredentials();
                boolean iiifAllowCredentials = configuration.getIiifAllowCredentials();
                boolean signpostingAllowCredentials = configuration.getSignpostingAllowCredentials();
                int corsMaxAge = configuration.getCorsMaxAge();
                if (corsAllowedOrigins != null) {
                    registry.addMapping("/api/**").allowedMethods(CorsConfiguration.ALL)
                            // Set Access-Control-Allow-Credentials to "true" and specify which origins are valid
                            // for our Access-Control-Allow-Origin header
                            // for our Access-Control-Allow-Origin header
                            .allowCredentials(corsAllowCredentials).allowedOrigins(corsAllowedOrigins)
                            // Allow list of request preflight headers allowed to be sent to us from the client
                            .allowedHeaders(CORS_ALLOWED_HEADERS)
                            // Allow list of response headers allowed to be sent by us (the server) to the client
                            .exposedHeaders(CORS_EXPOSED_HEADERS)
                            .maxAge(corsMaxAge);
                }
                if (iiifAllowedOrigins != null) {
                    registry.addMapping("/iiif/**").allowedMethods(CorsConfiguration.ALL)
                            // Set Access-Control-Allow-Credentials to "true" and specify which origins are valid
                            // for our Access-Control-Allow-Origin header
                            .allowCredentials(iiifAllowCredentials).allowedOrigins(iiifAllowedOrigins)
                            // Allow list of request preflight headers allowed to be sent to us from the client
                            .allowedHeaders(CORS_ALLOWED_HEADERS)
                            // Allow list of response headers allowed to be sent by us (the server) to the client
                            .exposedHeaders(CORS_EXPOSED_HEADERS)
                            .maxAge(corsMaxAge);
                }
                if (signpostingAllowedOrigins != null) {
                    registry.addMapping("/signposting/**").allowedMethods(CorsConfiguration.ALL)
                            // Set Access-Control-Allow-Credentials to "true" and specify which origins are valid
                            // for our Access-Control-Allow-Origin header
                            .allowCredentials(signpostingAllowCredentials).allowedOrigins(signpostingAllowedOrigins)
                            // Allow list of request preflight headers allowed to be sent to us from the client
                            .allowedHeaders(CORS_ALLOWED_HEADERS)
                            // Allow list of response headers allowed to be sent by us (the server) to the client
                            .exposedHeaders(CORS_EXPOSED_HEADERS)
                            .maxAge(corsMaxAge);
                }
            }

            /**
             * Add a ViewController for the root path, to load HAL Browser
             * @param registry ViewControllerRegistry
             */
            @Override
            public void addViewControllers(ViewControllerRegistry registry) {
                // Ensure accessing the root path will load the index.html of the HAL Browser
                registry.addViewController("/").setViewName("forward:/index.html");
            }

            /**
             * Add a new ResourceHandler to allow us to use WebJars.org to pull in web dependencies
             * dynamically for HAL Browser, etc.
             * @param registry ResourceHandlerRegistry
             */
            @Override
            public void addResourceHandlers(ResourceHandlerRegistry registry) {
                // First, "mount" the Hal Browser resources at the /browser path
                // NOTE: the hal-browser directory uses the version of the Hal browser, so this needs to be synced
                // with the org.webjars.hal-browser version in the POM
                registry
                    .addResourceHandler("/browser/**")
                    .addResourceLocations("/webjars/hal-browser/ad9b865/");

                // Make all other Webjars available off the /webjars path
                registry
                    .addResourceHandler("/webjars/**")
                    .addResourceLocations("/webjars/", "classpath:/META-INF/resources/webjars/");
            }

            @Override
            public void addArgumentResolvers(@NonNull List<HandlerMethodArgumentResolver> argumentResolvers) {
                argumentResolvers.add(new SearchFilterResolver());
            }
        };
    }

    @PostConstruct
    public void setDefaultTimezone() {
        // Set the default timezone in Spring Boot to UTC.
        // This ensures that Spring Boot doesn't attempt to change the timezone of dates that are read from the
        // database (via Hibernate). We store all dates in the database as UTC.
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
    }
}
