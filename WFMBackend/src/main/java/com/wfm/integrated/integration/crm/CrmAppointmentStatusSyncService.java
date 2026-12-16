package com.wfm.integrated.integration.crm;

import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;
import org.springframework.stereotype.Service;

@Service
public class CrmAppointmentStatusSyncService {

    private final CrmAppointmentCallbackClient callbackClient;

    public CrmAppointmentStatusSyncService(CrmAppointmentCallbackClient callbackClient) {
        this.callbackClient = callbackClient;
    }

    public void onAppointmentCreated(Appointment appointment, String correlationId) {
        callbackClient.notifyAppointmentCreated(appointment, correlationId);
    }

    public void onAppointmentStateChanged(Appointment appointment, String correlationId) {
        callbackClient.notifyAppointmentStateChange(appointment, correlationId);
    }
}
