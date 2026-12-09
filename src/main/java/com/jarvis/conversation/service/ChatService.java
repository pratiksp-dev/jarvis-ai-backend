package com.jarvis.conversation.service;

import com.jarvis.ai.model.AIHistoryTurn;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.ai.service.AIProviderRouter;
import com.jarvis.ai.service.JarvisPromptBuilder;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.dto.ChatRequest;
import com.jarvis.conversation.dto.ChatResponse;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.model.MessageRole;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orchestrates conversational turns across the configured {@link AIProvider},
 * live backend integrations (weather, gold prices), device telemetry, and MySQL storage.
 */
@Service
public class ChatService {

    private static final int DEFAULT_CONTEXT_WINDOW = 20;
    private static final String WEATHER_TOOL_PREFIX = "LOOKUP_WEATHER:";
    private static final String GOLD_TOOL_PREFIX = "LOOKUP_GOLD:";

    private final AIProviderRouter aiProviderRouter;
    private final JarvisPromptBuilder promptBuilder;
    private final WeatherService weatherService;
    private final GoldPriceService goldPriceService;
    private final LocationService locationService;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final DeviceRepository deviceRepository;
    private final AssistantSettingsRepository settingsRepository;
    private final AppProperties appProperties;
    private final TransactionTemplate transactionTemplate;

    public ChatService(
            AIProviderRouter aiProviderRouter,
            JarvisPromptBuilder promptBuilder,
            WeatherService weatherService,
            GoldPriceService goldPriceService,
            LocationService locationService,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            DeviceRepository deviceRepository,
            AssistantSettingsRepository settingsRepository,
            AppProperties appProperties,
            TransactionTemplate transactionTemplate
    ) {
        this.aiProviderRouter = aiProviderRouter;
        this.promptBuilder = promptBuilder;
        this.weatherService = weatherService;
        this.goldPriceService = goldPriceService;
        this.locationService = locationService;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.deviceRepository = deviceRepository;
        this.settingsRepository = settingsRepository;
        this.appProperties = appProperties;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Loads recent context, invokes the active {@link AIProvider} outside DB write locks,
     * resolves any verified live tool lookups (weather / gold), and persists the turn atomically.
     */
    public ChatResponse processTurn(ChatRequest request) {
        String userText = request.message().trim();
        InputMode mode = request.inputMode() != null ? request.inputMode() : InputMode.TEXT;

        List<AIHistoryTurn> history = loadHistoryIfExisting(request.conversationId());
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElse(null);
        String assistantName = settings != null ? settings.getAssistantName() : "Jarvis";
        String deviceContext = buildDeviceContext(request);

        AIProvider provider = aiProviderRouter.getPrimaryProvider();
        AIResponse aiResponse = provider.generateReply(new AIRequest(
                promptBuilder.buildSystemPrompt(assistantName, deviceContext),
                history,
                userText
        ));

        aiResponse = resolveToolLookupIfRequested(
                provider,
                aiResponse,
                assistantName,
                deviceContext,
                request,
                history,
                userText
        );

        final AIResponse finalResponse = aiResponse;
        return transactionTemplate.execute(status -> {
            Device device = resolveDevice(request.deviceUid());
            Conversation conversation = resolveOrCreateConversation(request.conversationId(), userText, device);

            Message userMessage = messageRepository.save(new Message(
                    conversation,
                    device,
                    MessageRole.USER,
                    userText,
                    request.languageTag(),
                    mode,
                    null
            ));

            Message assistantMessage = messageRepository.save(new Message(
                    conversation,
                    device,
                    MessageRole.ASSISTANT,
                    finalResponse.content(),
                    request.languageTag(),
                    mode,
                    finalResponse.providerId()
            ));

            conversation.touch();
            conversationRepository.save(conversation);

            return new ChatResponse(
                    conversation.getId(),
                    userMessage.getId(),
                    assistantMessage.getId(),
                    assistantMessage.getContent(),
                    mode,
                    assistantMessage.getCreatedAt()
            );
        });
    }

    private String buildDeviceContext(ChatRequest request) {
        String localTime = (request.localTime() != null && !request.localTime().isBlank())
                ? request.localTime().trim()
                : Instant.now().toString();
        String timeZone = (request.timeZone() != null && !request.timeZone().isBlank())
                ? request.timeZone().trim()
                : "UTC";

        String locationSegment;
        if (request.latitude() != null && request.longitude() != null) {
            String resolved = locationService.resolveCoordinates(request.latitude(), request.longitude())
                    .map(ResolvedLocation::formatted)
                    .filter(s -> !s.isBlank())
                    .orElse("GPS coordinates available (reverse lookup temporarily unavailable)");
            locationSegment = "Current Location: " + resolved;
        } else {
            locationSegment = "Location: unavailable (permission not granted or unsupported)";
        }

        return "Local Time: %s | TimeZone: %s | %s"
                .formatted(localTime, timeZone, locationSegment);
    }

    private AIResponse resolveToolLookupIfRequested(
            AIProvider provider,
            AIResponse initialResponse,
            String assistantName,
            String deviceContext,
            ChatRequest request,
            List<AIHistoryTurn> history,
            String userText
    ) {
        String trimmed = initialResponse.content() != null ? initialResponse.content().trim() : "";

        if (trimmed.startsWith(WEATHER_TOOL_PREFIX)) {
            String target = trimmed.substring(WEATHER_TOOL_PREFIX.length()).trim();
            String facts = fetchWeatherFacts(target, request.latitude(), request.longitude());
            return provider.generateReply(new AIRequest(
                    promptBuilder.buildGroundedToolPrompt(assistantName, deviceContext, facts),
                    history,
                    userText
            ));
        }

        if (trimmed.startsWith(GOLD_TOOL_PREFIX)) {
            String country = trimmed.substring(GOLD_TOOL_PREFIX.length()).trim();
            String facts = fetchGoldFacts(country);
            return provider.generateReply(new AIRequest(
                    promptBuilder.buildGroundedToolPrompt(assistantName, deviceContext, facts),
                    history,
                    userText
            ));
        }

        return initialResponse;
    }

    private String fetchWeatherFacts(String target, Double latitude, Double longitude) {
        boolean wantsCurrent = target.isEmpty()
                || "CURRENT".equalsIgnoreCase(target)
                || "DEFAULT".equalsIgnoreCase(target);
        try {
            WeatherResponse w;
            if (wantsCurrent) {
                if (latitude == null || longitude == null) {
                    return "Device system location permission is not available. Politely ask which city they want the weather for, or suggest enabling browser location access.";
                }
                w = weatherService.getCurrentWeatherByCoordinates(latitude, longitude);
            } else {
                w = weatherService.getCurrentWeather(target);
            }
            String place = (w.country() != null && !w.country().isBlank())
                    ? w.location() + ", " + w.country()
                    : w.location();
            return "Location: %s | Condition: %s | Temperature: %.1f C (feels like %.1f C) | Humidity: %d%% | Wind: %.1f km/h | Observed: %s"
                    .formatted(
                            place,
                            w.condition(),
                            w.temperatureC(),
                            w.feelsLikeC(),
                            w.humidityPercent(),
                            w.windKmh(),
                            w.observedAt()
                    );
        } catch (Exception ex) {
            return "Live weather lookup failed (" + ex.getMessage()
                    + "). Inform the user honestly without guessing numbers.";
        }
    }

    private String fetchGoldFacts(String country) {
        try {
            GoldPriceResponse g = goldPriceService.getGoldPrice(country);
            return "Source: %s | Country: %s (%s) | Currency: %s | 24K Market: %.2f %s/g (%.2f %s/10g) | 24K Spot: %.2f %s/g | 22K Market: %.2f %s/g (%.2f %s/10g) | Updated: %s"
                    .formatted(
                            g.source(),
                            g.country(),
                            g.iso3(),
                            g.currency(),
                            g.perGram24kMarket(),
                            g.currency(),
                            g.per10Grams24kMarket(),
                            g.currency(),
                            g.perGram24kSpot(),
                            g.currency(),
                            g.perGram22kMarket(),
                            g.currency(),
                            g.per10Grams22kMarket(),
                            g.currency(),
                            g.updatedAt()
                    );
        } catch (Exception ex) {
            return "Live gold price lookup failed (" + ex.getMessage()
                    + "). Inform the user honestly without inventing prices.";
        }
    }

    private List<AIHistoryTurn> loadHistoryIfExisting(Long conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        if (!conversationRepository.existsById(conversationId)) {
            throw new ResourceNotFoundException("Conversation not found: " + conversationId);
        }
        int windowSize = appProperties.ai() != null && appProperties.ai().contextWindowMessages() > 0
                ? appProperties.ai().contextWindowMessages()
                : DEFAULT_CONTEXT_WINDOW;

        List<Message> recentDesc = messageRepository.findByConversationIdOrderByCreatedAtDesc(
                conversationId,
                PageRequest.of(0, windowSize)
        );
        if (recentDesc.isEmpty()) {
            return List.of();
        }
        List<AIHistoryTurn> chronological = new java.util.ArrayList<>(recentDesc.size());
        for (int i = recentDesc.size() - 1; i >= 0; i--) {
            Message msg = recentDesc.get(i);
            chronological.add(new AIHistoryTurn(msg.getRole(), msg.getContent()));
        }
        return Collections.unmodifiableList(chronological);
    }

    private Device resolveDevice(String deviceUid) {
        if (deviceUid == null || deviceUid.isBlank()) {
            return null;
        }
        return deviceRepository.findByDeviceUid(deviceUid.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private Conversation resolveOrCreateConversation(Long conversationId, String firstPrompt, Device device) {
        if (conversationId == null) {
            String title = buildTitle(firstPrompt);
            return conversationRepository.save(new Conversation(title, device));
        }
        return conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + conversationId));
    }

    private String buildTitle(String firstPrompt) {
        String singleLine = firstPrompt.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= 60 ? singleLine : singleLine.substring(0, 57) + "...";
    }
}
