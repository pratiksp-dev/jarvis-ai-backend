package com.jarvis.integration.desktop.service;

import jakarta.servlet.ServletContext;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpointConfig;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;
import org.springframework.web.context.ServletContextAware;

/**
 * Registers {@code /ws/agent} on Tomcat's built-in Jakarta WebSocket {@link ServerContainer}
 * without requiring external WebSocket starter downloads.
 */
@Component
public class AgentWebSocketRegistrar implements ServletContextAware, ApplicationListener<ApplicationReadyEvent> {

    public static final String WS_AGENT_PATH = "/ws/agent";

    private static final Logger log = LoggerFactory.getLogger(AgentWebSocketRegistrar.class);

    private final AgentWebSocketEndpoint endpoint;
    private final AgentPairingService pairingService;
    private ServletContext servletContext;
    private volatile boolean registered = false;

    public AgentWebSocketRegistrar(AgentWebSocketEndpoint endpoint, AgentPairingService pairingService) {
        this.endpoint = endpoint;
        this.pairingService = pairingService;
    }

    @Override
    public void setServletContext(ServletContext servletContext) {
        this.servletContext = servletContext;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (registered || servletContext == null) {
            return;
        }
        Object attr = servletContext.getAttribute(ServerContainer.class.getName());
        if (!(attr instanceof ServerContainer container)) {
            log.debug("No Jakarta WebSocket ServerContainer found (mock servlet test environment); skipping /ws/agent registration.");
            return;
        }
        try {
            ServerEndpointConfig.Configurator configurator = new ServerEndpointConfig.Configurator() {
                @Override
                public <T> T getEndpointInstance(Class<T> endpointClass) {
                    return endpointClass.cast(endpoint);
                }

                @Override
                public void modifyHandshake(
                        ServerEndpointConfig sec,
                        HandshakeRequest request,
                        HandshakeResponse response
                ) {
                    Map<String, Object> props = sec.getUserProperties();
                    synchronized (props) {
                        props.put(AgentWebSocketEndpoint.PROP_AUTHORIZED, Boolean.FALSE);
                        props.remove(AgentWebSocketEndpoint.PROP_PAIRING_ID);
                        props.remove(AgentWebSocketEndpoint.PROP_DEVICE_UID);

                        String query = request.getQueryString();
                        if (query != null && (query.toLowerCase(Locale.ROOT).contains("secret")
                                || query.toLowerCase(Locale.ROOT).contains("token"))) {
                            response.getHeaders().put("X-Tejas-Auth-Error", List.of("Query-string credentials are forbidden"));
                            return;
                        }

                        String pairingId = firstHeader(request.getHeaders(), "x-tejas-pairing-id");
                        String agentSecret = firstHeader(request.getHeaders(), "x-tejas-agent-secret");
                        String deviceUid = firstHeader(request.getHeaders(), "x-tejas-device-uid");

                        Optional<AgentPairingService.AuthenticatedAgent> auth =
                                pairingService.authenticateConnection(pairingId, agentSecret, deviceUid);
                        if (auth.isPresent()) {
                            props.put(AgentWebSocketEndpoint.PROP_AUTHORIZED, Boolean.TRUE);
                            props.put(AgentWebSocketEndpoint.PROP_PAIRING_ID, auth.get().pairingId());
                            props.put(AgentWebSocketEndpoint.PROP_DEVICE_UID, auth.get().deviceUid());
                        } else {
                            response.getHeaders().put("X-Tejas-Auth-Error", List.of("Invalid or revoked pairing credentials"));
                        }
                    }
                }
            };

            ServerEndpointConfig config = ServerEndpointConfig.Builder
                    .create(AgentWebSocketEndpoint.class, WS_AGENT_PATH)
                    .configurator(configurator)
                    .build();
            container.addEndpoint(config);
            registered = true;
            log.info("Registered authenticated Windows agent WebSocket relay at {}", WS_AGENT_PATH);
        } catch (Exception ex) {
            log.warn("Could not register {} WebSocket endpoint: {}", WS_AGENT_PATH, ex.getMessage());
        }
    }

    private String firstHeader(Map<String, List<String>> headers, String targetName) {
        if (headers == null) return null;
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(targetName)) {
                List<String> values = entry.getValue();
                return (values != null && !values.isEmpty()) ? values.get(0) : null;
            }
        }
        return null;
    }
}
