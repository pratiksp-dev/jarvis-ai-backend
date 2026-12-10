package com.jarvis.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.model.ApprovalRequest;
import com.jarvis.agent.model.TaskRun;
import com.jarvis.agent.model.TaskStatus;
import com.jarvis.agent.model.ToolExecutionLog;
import com.jarvis.agent.repository.ApprovalRequestRepository;
import com.jarvis.agent.repository.TaskRunRepository;
import com.jarvis.agent.repository.ToolExecutionLogRepository;
import com.jarvis.agent.tool.ToolRegistry;
import com.jarvis.agent.tool.builtin.DeleteConversationTool;
import com.jarvis.agent.tool.builtin.DeviceLocationTool;
import com.jarvis.agent.tool.builtin.DeviceTimeTool;
import com.jarvis.agent.tool.builtin.GoldPriceTool;
import com.jarvis.agent.tool.builtin.WeatherTool;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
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
import com.jarvis.conversation.service.ConversationService;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.gold.dto.GoldPriceResponse;
import com.jarvis.integration.gold.service.GoldPriceService;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import com.jarvis.integration.weather.dto.WeatherResponse;
import com.jarvis.integration.weather.service.WeatherService;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.model.MemorySourceType;
import com.jarvis.memory.repository.MemoryRepository;
import com.jarvis.memory.service.MemoryService;
import com.jarvis.memory.service.SecretRedactionGuard;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.util.List;
import java.util.Map;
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

    @Mock
    private TaskRunRepository taskRunRepository;

    @Mock
    private ToolExecutionLogRepository toolLogRepository;

    @Mock
    private ApprovalRequestRepository approvalRepository;

    @Mock
    private MemoryRepository memoryRepository;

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

        ConversationService convService = new ConversationService(
                conversationRepository,
                messageRepository,
                deviceRepository
        );
        ToolRegistry registry = new ToolRegistry(List.of(
                new WeatherTool(weatherService),
                new GoldPriceTool(goldPriceService),
                new DeviceLocationTool(locationService),
                new DeviceTimeTool(),
                new DeleteConversationTool(convService, conversationRepository)
        ));

        MemoryService memoryService = new MemoryService(
                memoryRepository,
                conversationRepository,
                deviceRepository,
                new SecretRedactionGuard()
        );

        chatService = new ChatService(
                router,
                new JarvisPromptBuilder(),
                registry,
                locationService,
                memoryService,
                conversationRepository,
                messageRepository,
                deviceRepository,
                settingsRepository,
                taskRunRepository,
                toolLogRepository,
                approvalRepository,
                props,
                directTxTemplate,
                new ObjectMapper()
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
        when(taskRunRepository.save(any(TaskRun.class))).thenAnswer(inv -> inv.getArgument(0));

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
        assertThat(response.taskStatus()).isEqualTo(TaskStatus.COMPLETED);
        ArgumentCaptor<AIRequest> captor = ArgumentCaptor.forClass(AIRequest.class);
        verify(aiProvider).generateReply(captor.capture());
        assertThat(captor.getValue().systemPrompt())
                .contains("Asia/Kolkata")
                .contains("06:50:00 PM")
                .contains("Current Location: Pune, Maharashtra, India");
        assertThat(captor.getValue().tools()).isNotEmpty();
    }

    @Test
    void executesMultiToolStructuredCallsAndLogsVerifiedResults() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(locationService.resolveCoordinates(18.5204, 73.8567)).thenReturn(Optional.of(
                new ResolvedLocation("", "Pune", "Maharashtra", "India", "Pune, Maharashtra, India")
        ));
        when(aiProvider.generateReply(any(AIRequest.class)))
                .thenReturn(new AIResponse(
                        "",
                        "gemini",
                        15,
                        40,
                        List.of(
                                new ToolCall("call-1", "get_weather", Map.of()),
                                new ToolCall("call-2", "get_gold_price", Map.of("country", "IND"))
                        )
                ))
                .thenReturn(new AIResponse(
                        "Pune is 28.4°C with clear skies, and 24K gold in India is 13,859.06 INR per gram.",
                        "gemini",
                        30,
                        80
                ));
        when(weatherService.getCurrentWeatherByCoordinates(18.5204, 73.8567)).thenReturn(new WeatherResponse(
                "Pune", "India", 18.5204, 73.8567, 28.4, 28.0, 34, 3.0, "Clear sky", "2026-12-09T18:45", "open-meteo"
        ));
        when(goldPriceService.getGoldPrice("IND")).thenReturn(new GoldPriceResponse(
                "India", "IND", "INR", 11359.56, 13859.06, 138590.6, 12704.14, 127041.4,
                3795.15, 93.10, "2026-12-09T13:00:00Z", "GoldPrice.Earth"
        ));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));
        when(taskRunRepository.save(any(TaskRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(toolLogRepository.save(any(ToolExecutionLog.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null, null, "Weather here and today's gold rate?", InputMode.VOICE,
                null, 18.5204, 73.8567, "Asia/Kolkata", null
        ));

        assertThat(response.reply()).contains("28.4°C").contains("13,859.06 INR");
        assertThat(response.taskStatus()).isEqualTo(TaskStatus.COMPLETED);
        verify(weatherService).getCurrentWeatherByCoordinates(18.5204, 73.8567);
        verify(goldPriceService).getGoldPrice("IND");
        verify(toolLogRepository, org.mockito.Mockito.times(2)).save(any(ToolExecutionLog.class));
    }

    @Test
    void pausesDestructiveToolForExplicitApprovalWithoutExecutingEarly() {
        when(settingsRepository.findById(1L)).thenReturn(Optional.empty());
        when(conversationRepository.findById(5L)).thenReturn(Optional.of(new Conversation("Old Chat", null)));
        when(aiProvider.generateReply(any(AIRequest.class))).thenReturn(new AIResponse(
                "",
                "gemini",
                12,
                35,
                List.of(new ToolCall("call-1", "delete_conversation", Map.of("conversationId", 5)))
        ));
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));
        when(taskRunRepository.save(any(TaskRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(approvalRepository.save(any(ApprovalRequest.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatResponse response = chatService.processTurn(new ChatRequest(
                null, null, "Delete conversation 5", InputMode.TEXT,
                null, null, null, "Asia/Kolkata", null
        ));

        assertThat(response.taskStatus()).isEqualTo(TaskStatus.AWAITING_APPROVAL);
        assertThat(response.pendingApproval()).isNotNull();
        assertThat(response.pendingApproval().toolName()).isEqualTo("delete_conversation");
        assertThat(response.pendingApproval().actionSummary()).contains("#5").contains("Old Chat");
        verify(conversationRepository, never()).deleteById(any());
        verify(approvalRepository).save(any(ApprovalRequest.class));
    }

    @Test
    void throwsNotFoundWhenConversationDoesNotExist() {
        when(conversationRepository.existsById(999L)).thenReturn(false);

        assertThatThrownBy(() -> chatService.processTurn(new ChatRequest(
                999L, null, "Hello", InputMode.TEXT, null, null, null, null, null
        ))).isInstanceOf(ResourceNotFoundException.class);

        verify(aiProvider, never()).generateReply(any());
    }
}
