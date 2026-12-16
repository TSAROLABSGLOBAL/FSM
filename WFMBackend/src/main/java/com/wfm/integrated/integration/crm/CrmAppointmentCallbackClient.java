package com.wfm.integrated.integration.crm;

import com.wfm.integrated.integration.tmf646.dto.Tmf646Dtos.Appointment;

public interface CrmAppointmentCallbackClient {

    void notifyAppointmentCreated(Appointment appointment, String correlationId);

    void notifyAppointmentStateChange(Appointment appointment, String correlationId);
}
