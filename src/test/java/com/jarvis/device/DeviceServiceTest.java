package com.jarvis.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.dto.DeviceResponse;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.device.service.DeviceService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class DeviceServiceTest {

    @Mock
    private DeviceRepository deviceRepository;

    private DeviceService deviceService;

    @BeforeEach
    void setUp() {
        TransactionTemplate directTxTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(new SimpleTransactionStatus());
            }
        };
        deviceService = new DeviceService(deviceRepository, directTxTemplate);
    }

    @Test
    void registerOrUpdateNormalizesUidAndCreatesNewDeviceWhenMissing() {
        String rawUid = "A1B2C3D4-E5F6-4789-ABCD-0123456789EF";
        String expectedUid = "a1b2c3d4-e5f6-4789-abcd-0123456789ef";
        when(deviceRepository.findByDeviceUid(expectedUid)).thenReturn(Optional.empty());
        when(deviceRepository.saveAndFlush(any(Device.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceResponse response = deviceService.registerOrUpdate(new DeviceRegistrationRequest(
                rawUid,
                "  Windows Laptop  ",
                DeviceType.WINDOWS_PWA
        ));

        assertThat(response.deviceUid()).isEqualTo(expectedUid);
        assertThat(response.deviceName()).isEqualTo("Windows Laptop");
        assertThat(response.deviceType()).isEqualTo(DeviceType.WINDOWS_PWA);
        verify(deviceRepository).saveAndFlush(any(Device.class));
    }

    @Test
    void registerOrUpdateUpdatesExistingDeviceWithoutCreatingDuplicate() {
        String uid = "11111111-2222-4333-8444-555555555555";
        Device existing = new Device(uid, "Old Name", DeviceType.OTHER);
        when(deviceRepository.findByDeviceUid(uid)).thenReturn(Optional.of(existing));
        when(deviceRepository.saveAndFlush(existing)).thenReturn(existing);

        DeviceResponse response = deviceService.registerOrUpdate(new DeviceRegistrationRequest(
                uid,
                "Android Tablet",
                DeviceType.ANDROID_TABLET_PWA
        ));

        assertThat(response.deviceName()).isEqualTo("Android Tablet");
        assertThat(response.deviceType()).isEqualTo(DeviceType.ANDROID_TABLET_PWA);
        assertThat(response.lastSeenAt()).isNotNull();
    }

    @Test
    void registerOrUpdateRetriesCleanlyOnConcurrentDuplicateKeyRace() {
        String uid = "678bbf0f-cc39-4c79-9892-dcc390ca76b0";
        Device committedByPeer = new Device(uid, "NODE-1", DeviceType.WINDOWS_PWA);

        when(deviceRepository.findByDeviceUid(uid))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(committedByPeer));
        when(deviceRepository.saveAndFlush(any(Device.class)))
                .thenThrow(new DataIntegrityViolationException("Duplicate entry"))
                .thenReturn(committedByPeer);

        DeviceResponse response = deviceService.registerOrUpdate(new DeviceRegistrationRequest(
                uid,
                "NODE-1",
                DeviceType.WINDOWS_PWA
        ));

        assertThat(response.deviceUid()).isEqualTo(uid);
        assertThat(response.deviceName()).isEqualTo("NODE-1");
    }

    @Test
    void getByUidThrowsResourceNotFoundWhenUnknown() {
        String uid = "99999999-8888-4777-8666-555555555555";
        when(deviceRepository.findByDeviceUid(uid)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deviceService.getByUid(uid))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(uid);
    }
}
