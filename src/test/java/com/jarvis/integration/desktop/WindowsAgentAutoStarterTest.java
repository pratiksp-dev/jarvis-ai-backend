package com.jarvis.integration.desktop.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WindowsAgentAutoStarterTest {

    private WindowsAgentClient stubClient(boolean reachable) {
        return new WindowsAgentClient() {
            @Override
            public Map<String, Object> invoke(String action, Map<String, Object> params) {
                return Map.of();
            }

            @Override
            public boolean isReachable() {
                return reachable;
            }

            @Override
            public boolean isScreenInspecting() {
                return false;
            }

            @Override
            public void setScreenInspecting(boolean active) {
            }
        };
    }

    @Test
    void enforcesWindowsLoopbackTokenAndFlagGuardsBeforeSpawning() {
        WindowsAgentAutoStarter valid = new WindowsAgentAutoStarter(
                stubClient(false), true, true, "", "ws://127.0.0.1:8765", "pair-token"
        );
        WindowsAgentAutoStarter disabled = new WindowsAgentAutoStarter(
                stubClient(false), true, false, "", "ws://127.0.0.1:8765", "pair-token"
        );
        WindowsAgentAutoStarter noToken = new WindowsAgentAutoStarter(
                stubClient(false), true, true, "", "ws://127.0.0.1:8765", "  "
        );
        WindowsAgentAutoStarter remoteHost = new WindowsAgentAutoStarter(
                stubClient(false), true, true, "", "ws://example.com:8765", "pair-token"
        );

        assertThat(valid.resolveAgentDirectory("")).isPresent()
                .get()
                .satisfies(path -> assertThat(Files.isRegularFile(path.resolve("src/index.js"))).isTrue());
        assertThat(valid.shouldAttemptAutoStart("Windows 11")).isTrue();
        assertThat(valid.shouldAttemptAutoStart("Linux")).isFalse();
        assertThat(disabled.shouldAttemptAutoStart("Windows 11")).isFalse();
        assertThat(noToken.shouldAttemptAutoStart("Windows 11")).isFalse();
        assertThat(remoteHost.shouldAttemptAutoStart("Windows 11")).isFalse();
        assertThat(disabled.ensureAgentRunning()).isFalse();
        assertThat(noToken.ensureAgentRunning()).isFalse();
        assertThat(remoteHost.ensureAgentRunning()).isFalse();
    }

    @Test
    void reusesAlreadyReachableAgentWithoutSpawningDuplicateProcess() {
        WindowsAgentAutoStarter alreadyRunning = new WindowsAgentAutoStarter(
                stubClient(true), true, true, "", "ws://127.0.0.1:8765", "pair-token"
        );
        assertThat(alreadyRunning.ensureAgentRunning()).isTrue();
    }
}
