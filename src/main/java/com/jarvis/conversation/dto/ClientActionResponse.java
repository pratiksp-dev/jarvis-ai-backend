package com.jarvis.conversation.dto;

/**
 * Safe client-side action instruction emitted when web/browser tools execute directly
 * in the user's active browser (e.g., cloud/mobile deployments without a local Windows agent).
 */
public record ClientActionResponse(
        String type,
        String url,
        String label
) {
}
