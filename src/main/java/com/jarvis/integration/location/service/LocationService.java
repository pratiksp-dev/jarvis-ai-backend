package com.jarvis.integration.location.service;

import com.jarvis.integration.location.dto.ResolvedLocation;
import java.util.Optional;

/**
 * Resolves device GPS coordinates into human-readable city and region names.
 */
public interface LocationService {

    Optional<ResolvedLocation> resolveCoordinates(double latitude, double longitude);
}
