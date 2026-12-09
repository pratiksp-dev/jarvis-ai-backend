package com.jarvis.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.ai.service.AIProviderRouter;
import com.jarvis.ai.service.JarvisPromptBuilder;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.config.AppProperties.AiProperties;
import com.jarvis.common.config.AppProperties.CorsProperties;
import com.jarvis.common.config.AppProperties.SecurityProperties;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.dto.ChatRequest;
import com.jarvis.conversation.dto.ChatResponse;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.conversation.service.ChatService;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private AIProvider aiProvider;

    @Mock
    private WeatherService weatherService;

    @Mock
    private GoldPriceService goldPriceService;

    @Mock
    private LocationService locationService;

    @Mock
    private ConversationRepository conversationRepository;

    @Mock
    private MessageRepository messageRepository;

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private AssistantSettingsRepository settingsRepository;

    private ChatService chatService;

    @BeforeEach
    void setUp() {
        when(aiProvider.providerId()).thenReturn("gemini");
        AppProperties props = new AppProperties(
                new AiProperties("gemini", 20, null),
                new SecurityProperties(false),
                new CorsProperties(List.of())
        );
        AIProviderRouter router = new AIProviderRouter(List.of(aiProvider), props);
        TransactionTemplate directTxTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(new SimpleTransactionStatus());
            }
        };

        chatService = new ChatService(
                router,
                new JarvisPromptBuilder(),
                weatherService,
                goldPriceService,
                locationService,
                conversationRepository,
                messageRepository,
                deviceRepository,
                settingsRepository,
                props,
                directTxTemplate
        );
    }

    @Test
    void passesDeviceLocalTimeTimezoneAndResolvedLocationIntoPrompt() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(locationService.resolveCoordinates(18.52, 73.85)).thenReturn(Optional.of(
                new ResolvedLocation("", "Pune", "Maharashtra", "India", "Pune, Maharashtra, India")
        ));
        when(aiProvider.generateReply(any(AIRequest.class)))
                .thenReturn(new AIResponse("You are currently in Pune, Maharashtra, India.", "gemini", 18, 120));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null,
                null,
                "Where am I and what time is it?",
                InputMode.VOICE,
                null,
                18.52,
                73.85,
                "Asia/Kolkata",
                "Wed, Dec 09, 2026, 06:50:00 PM"
        ));

        assertThat(response.reply()).isEqualTo("You are currently in Pune, Maharashtra, India.");
        ArgumentCaptor<AIRequest> captor = ArgumentCaptor.forClass(AIRequest.class);
        verify(aiProvider).generateReply(captor.capture());
        assertThat(captor.getValue().systemPrompt())
                .contains("Asia/Kolkata")
                .contains("06:50:00 PM")
                .contains("Current Location: Pune, Maharashtra, India");
    }

    @Test
    void resolvesCurrentDeviceCoordinatesWeatherWhenNoCityNamed() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(aiProvider.generateReply(any(AIRequest.class)))
                .thenReturn(new AIResponse("LOOKUP_WEATHER:CURRENT", "gemini", 10, 40))
                .thenReturn(new AIResponse("It is 28.4°C in Pune right now.", "gemini", 22, 80));
        when(weatherService.getCurrentWeatherByCoordinates(18.5204, 73.8567)).thenReturn(new WeatherResponse(
                "Pune",
                "India",
                18.5204,
                73.8567,
                28.4,
                28.0,
                34,
                3.0,
                "Clear sky",
                "2026-12-09T18:45",
                "open-meteo"
        ));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null,
                null,
                "How is the weather right now?",
                InputMode.VOICE,
                null,
                18.5204,
                73.8567,
                "Asia/Kolkata",
                null
        ));

        assertThat(response.reply()).isEqualTo("It is 28.4°C in Pune right now.");
        verify(weatherService).getCurrentWeatherByCoordinates(18.5204, 73.8567);
    }

    @Test
    void resolvesExplicitCityWeatherLikeNewYork() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(aiProvider.generateReply(any(AIRequest.class)))
                .thenReturn(new AIResponse("LOOKUP_WEATHER:New York", "gemini", 10, 40))
                .thenReturn(new AIResponse("New York is currently 4.2°C.", "gemini", 22, 80));
        when(weatherService.getCurrentWeather("New York")).thenReturn(new WeatherResponse(
                "New York",
                "United States",
                40.71,
                -74.00,
                4.2,
                1.5,
                62,
                14.0,
                "Mainly clear",
                "2026-12-09T08:15",
                "open-meteo"
        ));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null,
                null,
                "What is the weather in New York?",
                InputMode.VOICE,
                null,
                18.5204,
                73.8567,
                "Asia/Kolkata",
                null
        ));

        assertThat(response.reply()).isEqualTo("New York is currently 4.2°C.");
        verify(weatherService).getCurrentWeather("New York");
    }

    @Test
    void resolvesGoldPriceLookupViaGoldPriceEarth() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(aiProvider.generateReply(any(AIRequest.class)))
                .thenReturn(new AIResponse("LOOKUP_GOLD:IND", "gemini", 10, 40))
                .thenReturn(new AIResponse("24K gold in India is 13,859.06 INR per gram.", "gemini", 24, 90));
        when(goldPriceService.getGoldPrice("IND")).thenReturn(new GoldPriceResponse(
                "India",
                "IND",
                "INR",
                11359.56,
                13859.06,
                138590.6,
                12704.14,
                127041.4,
                3795.15,
                93.10,
                "2026-12-09T13:00:00Z",
                "GoldPrice.Earth"
        ));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null,
                null,
                "What is today's gold price?",
                InputMode.VOICE,
                null,
                null,
                null,
                "Asia/Kolkata",
                null
        ));

        assertThat(response.reply()).isEqualTo("24K gold in India is 13,859.06 INR per gram.");
        verify(goldPriceService).getGoldPrice("IND");
    }

    @Test
    void throwsNotFoundWhenConversationDoesNotExist() {
        when(conversationRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> chatService.processTurn(new ChatRequest(
                999L,
                null,
                "Hello",
                InputMode.TEXT,
                null,
                null,
                null,
                null,
                null
        ))).isInstanceOf(ResourceNotFoundException.class);

        verify(aiProvider, never()).generateReply(any());
    }
}
