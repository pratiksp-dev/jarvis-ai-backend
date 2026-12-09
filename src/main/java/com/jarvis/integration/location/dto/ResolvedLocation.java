package com.jarvis.integration.location.dto;

/**
 * Human-readable place details resolved from device coordinates.
 */
public record ResolvedLocation(
        String area,
        String city,
        String state,
        String country,
        String formatted
) {}
