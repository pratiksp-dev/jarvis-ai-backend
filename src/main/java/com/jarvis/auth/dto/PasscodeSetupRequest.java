package com.jarvis.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PasscodeSetupRequest(
        @NotBlank(message = "New passcode is required.")
        @Size(min = 6, max = 64, message = "Passcode must be between 6 and 64 characters.")
        String newPasscode,
        String currentPasscode
) {
}
