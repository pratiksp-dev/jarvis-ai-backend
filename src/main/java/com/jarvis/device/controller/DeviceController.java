package com.jarvis.device.controller;

import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.dto.DeviceResponse;
import com.jarvis.device.service.DeviceService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for registering and listing Jarvis client devices.
 */
@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    private final DeviceService deviceService;

    public DeviceController(DeviceService deviceService) {
        this.deviceService = deviceService;
    }

    @PostMapping("/register")
    public ResponseEntity<DeviceResponse> registerDevice(@Valid @RequestBody DeviceRegistrationRequest request) {
        return ResponseEntity.ok(deviceService.registerOrUpdate(request));
    }

    @GetMapping
    public ResponseEntity<List<DeviceResponse>> listDevices() {
        return ResponseEntity.ok(deviceService.listDevices());
    }

    @GetMapping("/{deviceUid}")
    public ResponseEntity<DeviceResponse> getDevice(@PathVariable String deviceUid) {
        return ResponseEntity.ok(deviceService.getByUid(deviceUid));
    }
}
