package com.jarvis;

import static org.assertj.core.api.Assertions.assertThat;

import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.model.MessageRole;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceSession;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.device.repository.DeviceSessionRepository;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.model.VoiceMode;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
class FlywaySchemaAndSeedIntegrationTest {

    @Autowired
    private AssistantSettingsRepository settingsRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceSessionRepository deviceSessionRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Test
    void flywaySeedsDefaultAssistantSettingsAndValidatesAllTables() {
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID)
                .orElseThrow();

        assertThat(settings.getAssistantName()).isEqualTo("Jarvis");
        assertThat(settings.getPreferredVoiceLang()).isEqualTo("en-IN");
        assertThat(settings.getVoiceMode()).isEqualTo(VoiceMode.CLICK_TO_TALK);
        assertThat(settings.isAutoSpeak()).isTrue();
        assertThat(settings.getStandbyTimeoutSec()).isEqualTo(12);
    }

    @Test
    @Transactional
    void persistsRelationalGraphAcrossDevicesSessionsConversationsAndMessages() {
        Device device = deviceRepository.save(new Device(
                UUID.randomUUID().toString(),
                "Test Windows Laptop",
                DeviceType.WINDOWS_PWA
        ));

        DeviceSession session = deviceSessionRepository.save(new DeviceSession(
                device,
                UUID.randomUUID().toString(),
                Instant.now().plusSeconds(3600)
        ));
        assertThat(session.isRevoked()).isFalse();

        Conversation conversation = conversationRepository.save(new Conversation("First Chat", device));
        Message message = messageRepository.save(new Message(
                conversation,
                device,
                MessageRole.USER,
                "Namaste Jarvis",
                "hi-IN",
                InputMode.TEXT,
                null
        ));

        assertThat(message.getId()).isNotNull();
        assertThat(messageRepository.findByConversationIdOrderByCreatedAtAsc(conversation.getId()))
                .hasSize(1)
                .first()
                .extracting(Message::getContent)
                .isEqualTo("Namaste Jarvis");
    }
}
